package io.github.abdelrahmanzaher74.karbona.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abdelrahmanzaher74.karbona.core.OfficeLink
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.Sync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the phone has any network at all. */
@Singleton
class Connection @Inject constructor(@ApplicationContext context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    val online: Boolean
        get() = manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    val changes: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(true) }
            override fun onLost(network: Network) { trySend(online) }
        }
        trySend(online)
        manager.registerNetworkCallback(internet(), callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    companion object {
        /** An office Wi-Fi without internet is fine, because the office computer is on it. So this does not ask for a tested connection. */
        fun internet(): NetworkRequest = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
    }
}

/** Runs [Sync] for whoever is signed in, one run at a time. */
@Singleton
class Sender @Inject constructor(
    private val data: PhoneData,
    private val client: OkHttpClient,
    private val connection: Connection,
    private val scope: CoroutineScope,
    @ApplicationContext private val context: Context,
) {
    private val one = Mutex()
    private val running = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = running

    /** True while a run is waiting for its turn. That one run takes everything along, so a second one would only repeat it. */
    private val asked = AtomicBoolean(false)

    suspend fun run(): Problem? = one.withLock {
        asked.set(false)
        val account = data.accountNow() ?: return null
        val office: OfficeLink = account.server?.let { HttpOffice(client, it, account.token) } ?: DemoOffice(connection::online)
        running.value = true
        try {
            Sync(data, office).run().also { data.remember(it) }
        } finally {
            running.value = false
        }
    }

    /** For signing in and out: an answer for the last technician must not arrive in the middle of it. */
    suspend fun <T> between(work: suspend () -> T): T = one.withLock { work() }

    /** Sends now if there is a network. The worker is the promise that it also happens if the app is closed or killed. */
    fun soon() {
        plan(WorkManager.getInstance(context))
        if (connection.online && asked.compareAndSet(false, true)) scope.launch { run() }
    }

    /** Nothing to plan while nobody is signed in. */
    suspend fun wake() {
        if (data.accountNow() != null) soon()
    }

    fun stop() {
        WorkManager.getInstance(context).run { cancelUniqueWork(SEND); cancelUniqueWork(CHECK) }
    }

    private fun plan(manager: WorkManager) {
        val network = Constraints.Builder().setRequiredNetworkRequest(Connection.internet(), NetworkType.CONNECTED).build()
        // KEEP: a run that is already waiting reads the outbox when it starts, so it takes the new change along
        manager.enqueueUniqueWork(
            SEND, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SendWorker>().setConstraints(network).setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES).build(),
        )
        // Brings new visits, and catches a change that was written in the last moment of the run above
        manager.enqueueUniquePeriodicWork(
            CHECK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SendWorker>(15, TimeUnit.MINUTES).setConstraints(network).build(),
        )
    }

    private companion object {
        const val SEND = "send"
        const val CHECK = "check"
    }
}

@HiltWorker
class SendWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val sender: Sender,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = when (sender.run()) {
        null -> Result.success()
        Problem.SIGNED_OUT -> Result.failure() // only a new code helps, and signing in plans a new run
        Problem.NO_ANSWER, Problem.OFFICE_ERROR -> Result.retry()
    }
}

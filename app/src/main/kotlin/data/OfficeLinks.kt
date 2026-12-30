package io.github.abdelrahmanzaher74.karbona.data

import io.github.abdelrahmanzaher74.karbona.core.FileToSend
import io.github.abdelrahmanzaher74.karbona.core.OfficeLink
import io.github.abdelrahmanzaher74.karbona.core.OfficeProblem
import io.github.abdelrahmanzaher74.karbona.core.Problem
import io.github.abdelrahmanzaher74.karbona.core.SignInAnswer
import io.github.abdelrahmanzaher74.karbona.core.SignInRequest
import io.github.abdelrahmanzaher74.karbona.core.SyncAnswer
import io.github.abdelrahmanzaher74.karbona.core.SyncRequest
import io.github.abdelrahmanzaher74.karbona.core.karbonaJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface SignInResult {
    class Open(val answer: SignInAnswer) : SignInResult
    data object WrongCode : SignInResult
    data object TooManyTries : SignInResult
    class Failed(val problem: Problem) : SignInResult
}

/** The real office, over http or https. */
class HttpOffice(private val client: OkHttpClient, private val server: String, private val token: String = "") : OfficeLink {
    suspend fun signIn(code: String): SignInResult = try {
        val request = Request.Builder().url("$server/api/sign-in").post(karbonaJson.encodeToString(SignInRequest.serializer(), SignInRequest(code)).toRequestBody(JSON))
        ask(request) { response ->
            when (response.code) {
                200 -> SignInResult.Open(response.read(SignInAnswer.serializer()))
                403 -> SignInResult.WrongCode
                429 -> SignInResult.TooManyTries
                else -> SignInResult.Failed(Problem.OFFICE_ERROR)
            }
        }
    } catch (problem: OfficeProblem) {
        SignInResult.Failed(problem.problem)
    }

    override suspend fun sync(request: SyncRequest): SyncAnswer {
        val body = karbonaJson.encodeToString(SyncRequest.serializer(), request).toRequestBody(JSON)
        return ask(signed("sync").post(body)) { it.checked().read(SyncAnswer.serializer()) }
    }

    override suspend fun sendFile(file: FileToSend) = ask(signed("files/${file.name}").put(file.file.asRequestBody(FILE))) {
        // The office says 204. Anything else that looks fine is a page of the network in between, and the photo did not arrive
        if (it.checked().code != 204) throw OfficeProblem(Problem.OFFICE_ERROR)
    }

    private fun signed(path: String) = Request.Builder().url("$server/api/$path").header("Authorization", "Bearer $token")

    private fun Response.checked() = when {
        isSuccessful -> this
        code == 401 -> throw OfficeProblem(Problem.SIGNED_OUT)
        else -> throw OfficeProblem(Problem.OFFICE_ERROR)
    }

    /** A hotel or café network can answer anything with its own page, so a strange answer is not an answer. */
    private fun <T> Response.read(type: DeserializationStrategy<T>): T = try {
        karbonaJson.decodeFromString(type, body.string())
    } catch (error: SerializationException) {
        throw OfficeProblem(Problem.OFFICE_ERROR, error)
    }

    private suspend fun <T> ask(request: Request.Builder, read: (Response) -> T): T = withContext(Dispatchers.IO) {
        try {
            client.newCall(request.build()).wait().use(read)
        } catch (error: IOException) {
            throw OfficeProblem(Problem.NO_ANSWER, error)
        }
    }

    private suspend fun Call.wait(): Response = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) = waiting.resume(response) { _, late, _ -> late.close() }
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)
        })
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        val FILE = "application/octet-stream".toMediaType()
    }
}

/** The office of the demo company. It is only here on the phone, but it can be reached only when the phone is online, like a real one. */
class DemoOffice(private val online: () -> Boolean) : OfficeLink {
    override suspend fun sync(request: SyncRequest): SyncAnswer {
        reach()
        return SyncAnswer(accepted = request.changes.map { it.id }, cursor = 1)
    }

    override suspend fun sendFile(file: FileToSend) = reach()

    private fun reach() {
        if (!online()) throw OfficeProblem(Problem.NO_ANSWER)
    }
}

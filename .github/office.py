"""Uses the office page like a person with a browser would.

  office.py code     makes a new sign-in code for the demo technician and prints it
  office.py report   checks that a finished report is there, with its photos and signature
"""
import http.cookiejar, os, re, sys, urllib.parse, urllib.request

HOME = "http://localhost:8080"
browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))


def get(path):
    return browser.open(HOME + path).read()


def post(path, **fields):
    request = urllib.request.Request(HOME + path, urllib.parse.urlencode(fields).encode(), {"Origin": HOME})
    return browser.open(request).read().decode()


post("/login", password=os.environ["OFFICE_PASSWORD"])
if sys.argv[1] == "code":
    technician = re.search(r'name="id" value="([^"]+)"', get("/technicians").decode())[1]
    print(re.search(r"<b dir=ltr>([A-Z0-9-]+)</b>", post("/technicians", id=technician, do="code"))[1])
else:
    visits = re.findall(r'href="(/visits/[^"]+)"', get("/").decode())
    done = [page for page in (get(visit).decode() for visit in visits) if "stamp done" in page]
    assert len(done) == 1, f"{len(done)} finished visits"
    files = set(re.findall(r"src='(/files/[^']+)'", done[0]))
    assert len(files) == 3, f"{len(files)} files instead of two photos and a signature"
    assert all(len(get(file)) > 500 for file in files)
    assert "الفلاتر كانت مسدودة" in done[0] and "300 ج.م" in done[0]
    print("The office has the report, both photos and the signature.")

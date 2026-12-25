"""Throws arrows at the pot by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The yard is a picture. What happens in it is read from what the debug build writes to the log (tag "tuho": "yard hx hy u full" (the hand on the screen, the pixels a metre,
the pixels of the hardest pull), "arrow 3 3450 -500" (which arrow is in the hand, the pot's place and the wind in thousandths), "throw 4120 5870" (the speed across and up, in thousandths),
"in 2 5" (the points it made, the score), "out 3" (how: 2 ground, 3 rim, 4 pot, 5 gone), "over 9 6" (score, arrows in), "again").
The script works out a throw that should go in, pulls for it, and then, from the speed the app says the arrow really left with, flies the arrow again
by its own sums (the same as core/Tuho.kt's) and compares how it ended.
"""
import math, queue, re, subprocess, sys, threading, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.tuho.debug"
OUT.mkdir(parents=True, exist_ok=True)
HAPPENED = ("arrow", "throw", "in", "out", "over", "again")
HINT, RULES = "화면을 누른 채 뒤로 당겼다", "화살을 던져 항아리에"
# As in core/Tuho.kt.
G, HAND_X, HAND_Y, MOUTH_Y, MOUTH, RIM, BODY, FIELD, SLOW, FAST, STEP, ARROWS = 9.8, 1.15, 1.05, 1.14, .19, .03, .3, 6.5, 2.5, 8.5, 1 / 240, 10
NECK, EAR, FOOT = .13, .22, .2
def wide(y): return FOOT if y < .22 else BODY if y < .62 else NECK if y < .77 else EAR if y < .97 else NECK
IN, GROUND, RIMMED, POT, GONE = 1, 2, 3, 4, 5

def fly(vx, vy, pot, wind):
    """How a throw ends (the script's own flight of the arrow)."""
    x, y = HAND_X, HAND_Y
    while True:
        px, py = x, y; vx += wind * STEP; vy -= G * STEP; x += vx * STEP; y += vy * STEP
        if py > MOUTH_Y >= y:
            at = px + (x - px) * (py - MOUTH_Y) / (py - y)
            if pot - MOUTH <= at <= pot + MOUTH: return IN
            if pot - MOUTH - RIM <= at <= pot + MOUTH + RIM: return RIMMED
        if 0 < y < MOUTH_Y and abs(x - pot) <= wide(y): return POT
        if y <= 0: return GROUND
        if x > FIELD or x < 0: return GONE
def sure(vx, vy, pot, wind):
    """How a throw ends, or None if it is too near an edge to call (the app's sums are in shorter numbers than these)."""
    ends = {fly(vx, vy, pot + d, wind) for d in (-.006, 0, .006)}; return ends.pop() if len(ends) == 1 else None
def solve(pot, wind, angle=55):
    """A throw at an angle that goes in: the speed is found by halving."""
    c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    def off(v):
        x, y, vx, vy = HAND_X, HAND_Y, c * v, s * v
        while True:
            px, py = x, y; vx += wind * STEP; vy -= G * STEP; x += vx * STEP; y += vy * STEP
            if py > MOUTH_Y >= y: return px + (x - px) * (py - MOUTH_Y) / (py - y) - pot
            if y <= 0 or x > 60: return 99 if x > pot else -99
    low, high = SLOW, FAST
    for _ in range(40):
        mid = (low + high) / 2
        if off(mid) < 0: low = mid
        else: high = mid
    v = (low + high) / 2; return c * v, s * v

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""

class Log:
    """What the debug build says as it happens, each word with the moment it arrived here."""
    def __init__(self):
        subprocess.run(["adb", "logcat", "-c"], check=False, timeout=60)
        self.p = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "tuho:D"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.q = queue.Queue(); self.all = []; self.box = None
        threading.Thread(target=self.read, daemon=True).start()
    def read(self):
        for line in self.p.stdout: self.q.put((time.time(), line.decode("utf-8", "replace").split()))
    def take(self, wait=0.0):
        """Takes in what was said since the last call; waits up to `wait` seconds for the first of it."""
        got = []
        try:
            got.append(self.q.get(timeout=wait) if wait > 0 else self.q.get_nowait())
            while True: got.append(self.q.get_nowait())
        except queue.Empty: pass
        for t, w in got:
            if not w: continue
            if w[0] == "yard" and len(w) == 5: self.box = tuple(int(v) for v in w[1:])
            elif w[0] in HAPPENED: self.all.append((t, w))
    def said(self, word, since=0.0, until=None): self.take(); return [w for t, w in self.all if w[0] == word and t >= since and (until is None or t < until)]
    def wait(self, word, seconds, since):
        """The first time `word` is said after the moment `since`, waited for up to some seconds from now; None if it is not said."""
        end = time.time() + seconds
        while True:
            x = self.said(word, since)
            if x or time.time() >= end: return x[0] if x else None
            self.take(.3)

def screen(tries=4):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the yard: it is told to wait. A screen that could not be read is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m and tries: x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1); return screen(tries - 1)
    if "<node" not in xml and tries: time.sleep(.3); return screen(tries - 1)
    return xml
def tap(p, rest=.15): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(rest)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.4); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", says(xml)[:30], "| saved:", saved(), "| the log's last words:", [" ".join(w) for t, w in log.all[-25:]], flush=True)
        raise SystemExit(what)
def nodes(xml):
    out = []
    for n in re.findall(r"<node [^>]*>", xml):
        words = re.search(r'content-desc="([^"]+)"', n) or re.search(r'text="([^"]+)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if words and b: out.append((words[1], tuple(int(v) for v in b.groups())))
    return out
def says(xml=None): return [w for w, b in nodes(xml or screen())]
def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
def find(words, xml=None, starts=False):
    b = next((b for w, b in nodes(xml or screen()) if (w.startswith(words) if starts else w == words)), None)
    return middle(b) if b else None
def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
def yard(xml=None):
    """The yard as the screen tells it: the arrows left, the score, and which panel is up. None while it cannot be read."""
    xml = xml or screen(); g = {"xml": xml, "left": None, "score": None, "panel": None}
    for w in says(xml):
        if x := re.fullmatch(r"남은 화살 (\d+)개", w): g["left"] = int(x[1])
        elif x := re.fullmatch(r"점수 (\d+)", w): g["score"] = int(x[1])
        elif w == "다시 던지기": g["panel"] = "end"
        elif w.startswith(RULES): g["panel"] = "rules"
    return g if g["left"] is not None and g["score"] is not None else None
def saved():
    """What is written down (the debug build only): the best score, the most arrows in, rounds thrown to the end."""
    b = re.search(r'name="best">1;(\d+);(\d+);(\d+)<', save()); return tuple(int(v) for v in b.groups()) if b else None
def start(fresh=False, seed=7):
    """Opens the game on a round of its own, `fresh` with nothing written down at all (the debug build only). Gives the yard as it came up."""
    sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.tuho.ui.MainActivity --ei seed {seed}"); began = time.time(); g = yard()
    while not g:
        if time.time() - began > 40: check(False, "the yard came up")
        time.sleep(1); g = yard()
    return g
def pull(vx, vy, high=.4):
    """Pulls for a throw of a speed across and up: from the middle of the screen back and down, as far as that speed wants, and lets go."""
    hx, hy, u, full = log.box; v = math.hypot(vx, vy); far = (v - SLOW) / (FAST - SLOW) * full
    x0, y0 = WIDE * .62, HIGH * high; x1, y1 = x0 - vx / v * far, y0 + vy / v * far
    sh(f"input swipe {int(x0)} {int(y0)} {int(x1)} {int(y1)} 900")
def arrow(since):
    """The arrow in hand as the app last told it: its number, the pot's place and the wind."""
    w = log.said("arrow", since)[-1]; return int(w[1]), int(w[2]) / 1000, int(w[3]) / 1000

adb("install", "-r", DEBUG); log = Log(); WIDE, HIGH = (int(v) for v in re.search(r"(\d+)x(\d+)", sh("wm size")).groups())
t0 = time.time(); g = start(fresh=True); shot("1-start"); log.take()
check(g["left"] == ARROWS and g["score"] == 0 and g["panel"] is None and named(HINT, g["xml"], starts=True), "a new round waits: ten arrows, no points")
b = log.box; check(b is not None and 0 < b[0] < WIDE / 2 and 0 < b[1] < HIGH and b[2] > 20 and b[3] > 100 and saved() is None, f"the yard is told where it is ({b}), and nothing is written down yet")
check(arrow(t0) == (0, 3.0, 0.0), f"the first arrow is in the hand, the pot near and no wind: {arrow(t0)}")
HELP = find("놀이 방법", g["xml"])
tap(HELP); check(lambda: (yard() or {}).get("panel") == "rules", "the rules open"); shot("2-rules"); sh("input keyevent 4"); check(lambda: (lambda s: s is not None and s["panel"] is None)(yard()), "back closes them")
tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off"); g = start(); check(named("소리 켜기", g["xml"]), "and stays off"); tap(find("소리 켜기")); check(lambda: named("소리 끄기"), "and on again")

# A touch, and a pull too short to mean a throw, throw nothing.
t = time.time(); tap((WIDE * .6, HIGH * .4)); sh(f"input swipe {int(WIDE * .6)} {int(HIGH * .4)} {int(WIDE * .6 - 30)} {int(HIGH * .4 + 20)} 400"); time.sleep(1)
check(not log.said("throw", t) and (yard() or {}).get("left") == ARROWS, "a touch and a short pull throw nothing")

# The round: each arrow is pulled for as the sums say it goes in, but the third is thrown weakly on purpose. What the app says came of each is checked against the script's own flight.
t0 = time.time(); g = start(); log.take(); ends = []; score = 0; row = 0; unsure = 0
for i in range(ARROWS):
    n, pot, wind = arrow(t0); check(n == i and 2.7 <= pot <= 4.45 and abs(wind) <= 1.5, f"arrow {i}: the pot at {pot}, wind {wind}")
    vx, vy = solve(pot, wind); weak = i == 2
    if weak: vx, vy = vx * .8, vy * .8  # (weaker than that is too short a pull to be a throw at all)
    t = time.time(); pull(vx, vy); w = log.wait("throw", 4, t); check(w is not None, f"arrow {i} is thrown"); ax, ay = int(w[1]) / 1000, int(w[2]) / 1000
    check(abs(ax - vx) < .35 and abs(ay - vy) < .35, f"about as it was pulled for: {ax, ay} for {round(vx, 2), round(vy, 2)}")
    end = None; until = time.time() + 8
    while end is None and time.time() < until: log.take(.3); end = next((x for a, x in log.all if a >= t and x[0] in ("in", "out")), None)
    check(end is not None, f"arrow {i} comes to an end"); mine = sure(ax, ay, pot, wind); got = IN if end[0] == "in" else int(end[1])
    if mine is None: unsure += 1; print("too near an edge to call:", i, end, flush=True)
    else: check(got == mine, f"arrow {i} ended as its flight says: {end} (the script: {mine})")
    if weak: check(got != IN, "the weak throw does not go in")
    if got == IN: row += 1; made = 2 if row >= 2 else 1; score += made; check(end == ["in", str(made), str(score)], f"it makes {made}: {end}")
    else: row = 0
    ends.append(got)
    if i == 4: shot("3-thrown")
    time.sleep(1.0)
potted = sum(1 for e in ends if e == IN); over = log.wait("over", 6, t0); check(over == ["over", str(score), str(potted)], f"the round is over with what was counted: {over}")
check(unsure <= 3 and potted >= 3, f"{potted} of the arrows pulled for by the sums went in ({unsure} too near an edge to call)")
check(lambda: (yard() or {}).get("panel") == "end", "the end panel comes up"); g = yard(); shot("4-end")
check(named(f"{potted}개 넣음", g["xml"]) and named(f"{score}점", g["xml"]) and g["left"] == 0 and g["score"] == score and named(f"최고 {score}점", g["xml"]) and not named("새 기록", g["xml"]), "the panel says how the round went; a first round beats nothing")
check(lambda: saved() == (score, potted, 1), "written down")
# (Begun under the panel: a touch on the panel itself never reaches the yard.)
t = time.time(); pull(*solve(3.0, 0), high=.8); time.sleep(1.5); check(not log.said("throw", t) and (yard() or {}).get("panel") == "end", "after the end nothing is thrown")
t = time.time(); tap(find("다시 던지기", g["xml"])); check(log.wait("again", 5, t) is not None, "again"); g = yard()
check(g is not None and g["panel"] is None and g["left"] == ARROWS and g["score"] == 0 and named(f"최고 {score}", g["xml"]) and not named(HINT, g["xml"], starts=True), "a new round waits, the best at the top, and the first hint is gone")
n, pot, wind = arrow(t); check(n == 0 and pot == 3.0 and wind == 0, "its first arrow is in the hand")

# Other shapes of screen: opened anew in each, the hand is on the screen and a pull throws.
def whole(what, wide, high):
    global WIDE, HIGH
    log.take(); log.box = None; g = start(); log.take(); b = log.box; WIDE, HIGH = wide, high
    shot(what.replace(" ", "-")); check(b is not None and 0 < b[0] < wide * .6 and 0 < b[1] < high and b[2] > 20 and g["panel"] is None, f"{what}: the yard is on the screen ({b})")
    t = time.time(); pull(*solve(3.0, 0)); check(log.wait("throw", 4, t) is not None, f"{what}: a pull throws"); check(lambda: bool(log.said("in", t) or log.said("out", t)), f"{what}: and the arrow comes to an end")
W0, H0 = WIDE, HIGH
sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 720, 1280)
sh("wm size reset; wm density reset; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); whole("on its side", H0, W0)
sh("settings put system user_rotation 0"); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", W0, H0)
sh("settings put system font_scale 1.0"); time.sleep(1); start(); log.take(); BOX = log.box; WIDE, HIGH = W0, H0

# The release build says nothing to the log: an arrow is thrown, as the screen's count of arrows tells.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.tuho"
sh("input keyevent 3"); time.sleep(.6); sh(f"am start -W -n {PKG}/com.jeiel85.tuho.ui.MainActivity"); check(lambda: (yard() or {}).get("left") == ARROWS, "the release build opens on a new round", 30)
log.box = BOX; t = time.time(); pull(*solve(3.0, 0)); check(lambda: (yard() or {}).get("left") == ARROWS - 1, "an arrow is thrown in the release build", 12); shot("9-release")
check(not [w for w in HAPPENED if log.said(w, t)], "the release build writes nothing to the log")
# (Only this app's crashes: another app of the emulator may well have crashed meanwhile.)
crashes = adb("logcat", "-b", "crash", "-d"); bad = [l for l in crashes.splitlines() if "com.jeiel85.tuho" in l]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)

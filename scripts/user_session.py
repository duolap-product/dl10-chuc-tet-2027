#!/usr/bin/env python3
"""
Mô phỏng một phiên người dùng (3-5 phút) cho app Chúc Tết 2027 qua adb + uiautomator.

Mục đích: smoke test / QA toàn bộ luồng tính năng, kể cả các vị trí quảng cáo
(rewarded, interstitial, banner) để kiểm tra callback thưởng, AdPolicy, onDismissed...

CHỈ chạy với bản DEBUG (quảng cáo test của Google). Script từ chối chạy trên bản
release vì tự động tạo lượt hiển thị/nhấp quảng cáo thật là "invalid traffic" theo
chính sách AdMob và có thể khiến tài khoản AdMob bị khoá, doanh thu bị thu hồi.

Ví dụ:
    scripts/.venv/bin/python scripts/user_session.py                  # 1 phiên ngẫu nhiên 3-5 phút
    scripts/.venv/bin/python scripts/user_session.py --sessions 5 --gap 60
    scripts/.venv/bin/python scripts/user_session.py --serial RFCNA0FRHHH --only dapchuot,oanquan
"""
import argparse
import random
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

try:
    import uiautomator2 as u2   # uiautomator dump gốc lỗi "could not get idle state" vì app animate liên tục
except ImportError:
    sys.exit("Thiếu uiautomator2. Cài: python3 -m venv scripts/.venv && scripts/.venv/bin/pip install uiautomator2\n"
             "rồi chạy bằng scripts/.venv/bin/python scripts/user_session.py")

PKG = "online.duolap.tetviet"
MAIN = f"{PKG}/.activities.MainActivity"
RID = f"{PKG}:id/"
AD_ACTIVITY_HINTS = ("com.google.android.gms.ads", "AdActivity")
# Chỉ bấm nút đóng/bỏ qua, KHÔNG bao giờ bấm CTA của quảng cáo (Cài đặt, Install…)
CLOSE_WORDS = ("close", "đóng", "skip", "bỏ qua", "tiếp tục đến ứng dụng", "continue to app")


def log(msg):
    print(time.strftime("[%H:%M:%S] ") + msg, flush=True)


def human_pause(lo=0.6, hi=1.8):
    time.sleep(random.uniform(lo, hi))


class Device:
    def __init__(self, serial=None):
        self.base = ["adb"] + (["-s", serial] if serial else [])
        self.u = u2.connect(serial) if serial else u2.connect()
        self.cache = {}          # id -> (x, y): toạ độ lần cuối thấy, dùng khi dump lỗi
        self.root = None
        size = self.sh("wm size")
        m = re.findall(r"(\d+)x(\d+)", size)
        self.w, self.h = map(int, m[-1]) if m else (1080, 2400)
        dens = re.findall(r"(\d+)", self.sh("wm density"))
        self.density = int(dens[-1]) / 160.0 if dens else 2.75

    # ---------- adb cơ bản ----------
    def sh(self, cmd, timeout=20):
        try:
            return subprocess.run(self.base + ["shell", cmd], capture_output=True,
                                  text=True, timeout=timeout).stdout
        except subprocess.TimeoutExpired:
            return ""

    def tap(self, x, y):
        self.u.click(int(x), int(y))

    def swipe(self, x1, y1, x2, y2, ms=350):
        self.sh(f"input swipe {int(x1)} {int(y1)} {int(x2)} {int(y2)} {ms}")

    def back(self):
        self.sh("input keyevent KEYCODE_BACK")

    def text(self, s):
        self.sh("input text " + s.replace(" ", "%s"))

    def wake(self):
        """Bật màn hình, vuốt mở khoá (không có mã PIN) và giữ màn sáng khi cắm USB."""
        self.sh("input keyevent KEYCODE_WAKEUP")
        time.sleep(0.8)
        if "mDreamingLockscreen=true" in self.sh("dumpsys window | grep mDreamingLockscreen") or \
                "isStatusBarKeyguard=true" in self.sh("dumpsys window | grep isStatusBarKeyguard"):
            self.swipe(self.w // 2, self.h * 0.85, self.w // 2, self.h * 0.25, 300)
            time.sleep(1)
        self.sh("svc power stayon usb")
        locked = "mDreamingLockscreen=true" in self.sh("dumpsys window | grep mDreamingLockscreen")
        if locked:
            log("! Màn hình đang khoá bằng mã PIN/mật khẩu, hãy mở khoá thủ công.")
        return not locked

    def dp(self, v):
        return v * self.density

    def top_activity(self):
        out = self.sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'")
        return out.strip().splitlines()[0] if out.strip() else ""

    def in_ad(self):
        return any(h in self.top_activity() for h in AD_ACTIVITY_HINTS)

    def in_app(self):
        return PKG in self.top_activity()

    # ---------- uiautomator ----------
    def dump(self, retries=2):
        for _ in range(retries + 1):
            try:
                out = self.u.dump_hierarchy()
            except Exception:
                out = ""
            if "<hierarchy" in out:
                try:
                    self.root = ET.fromstring(out[out.index("<hierarchy"):])
                    for n in self.root.iter("node"):
                        rid = n.get("resource-id", "")
                        if rid.startswith(RID):
                            c = self._center(n)
                            if c:
                                self.cache[rid[len(RID):]] = c
                    return self.root
                except ET.ParseError:
                    pass
            time.sleep(0.8)
        self.root = None
        return None

    @staticmethod
    def _bounds(node):
        m = re.findall(r"\d+", node.get("bounds", ""))
        return tuple(map(int, m)) if len(m) == 4 else None

    def _center(self, node):
        b = self._bounds(node)
        if not b or b[2] <= b[0] or b[3] <= b[1]:
            return None
        return ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)

    def node(self, rid, fresh=True):
        if fresh:
            self.dump()
        if self.root is None:
            return None
        for n in self.root.iter("node"):
            if n.get("resource-id") == RID + rid:
                return n
        return None

    def bounds(self, rid, fresh=True):
        n = self.node(rid, fresh)
        return self._bounds(n) if n is not None else None

    def exists(self, rid, fresh=True):
        return self.node(rid, fresh) is not None

    def wait_for(self, rid, timeout=8.0):
        end = time.time() + timeout
        while time.time() < end:
            if self.exists(rid):
                return True
            time.sleep(0.5)
        return False

    def tap_id(self, rid, fresh=True, use_cache=False, pause=True):
        n = self.node(rid, fresh)
        c = self._center(n) if n is not None else (self.cache.get(rid) if use_cache else None)
        if not c:
            return False
        self.tap(*c)
        if pause:
            human_pause()
        return True

    def tap_first_of(self, *rids):
        self.dump()
        for r in rids:
            if self.tap_id(r, fresh=False):
                return r
        return None

    def scroll_in(self, rid, times=2, fresh=True):
        b = self.bounds(rid, fresh) or (0, int(self.h * 0.25), self.w, int(self.h * 0.85))
        x = (b[0] + b[2]) // 2
        for _ in range(times):
            y1 = b[1] + (b[3] - b[1]) * random.uniform(0.7, 0.85)
            y2 = b[1] + (b[3] - b[1]) * random.uniform(0.15, 0.3)
            self.swipe(x + random.randint(-40, 40), y1, x + random.randint(-40, 40), y2,
                       random.randint(250, 500))
            human_pause(0.8, 2.0)

    def tap_inside(self, rid, fx=0.25, fy=0.2, fresh=True):
        """Chạm vào item đầu tiên trong RecyclerView (tỉ lệ fx, fy của bounds)."""
        b = self.bounds(rid, fresh)
        if not b:
            return False
        self.tap(b[0] + (b[2] - b[0]) * fx, b[1] + (b[3] - b[1]) * fy)
        human_pause()
        return True


def mole_in_hole(img, b):
    """Phân loại ô Đập Chuột từ ảnh chụp: None (trống), "mole" (chuột thường/vàng), "bomb" (pháo đỏ).
    Lấy mẫu vùng ngay trên miệng hố: bỏ pixel cỏ (xanh) và lòng hố (tối), phần còn lại là vật trồi lên."""
    l, t, r, bt = b
    w, h = r - l, bt - t
    obj = red = tot = 0
    for yy in range(int(t + h * .55), int(t + h * .85), 8):
        for xx in range(int(l + w * .3), int(l + w * .7), 8):
            pr, pg, pb = img.getpixel((xx, yy))[:3]
            tot += 1
            if pg > pr + 25 and pg > pb:
                continue
            if max(pr, pg, pb) < 75:
                continue
            obj += 1
            if pr > 170 and pg < 90 and pb < 90:
                red += 1
    if tot == 0 or obj < tot * 0.18:
        return None
    return "bomb" if red > obj * 0.3 else "mole"


class Session:
    def __init__(self, dev, duration, watch_rewarded=True):
        self.d = dev
        self.deadline = time.time() + duration
        self.watch_rewarded = watch_rewarded
        self.ads_seen = 0

    def left(self):
        return self.deadline - time.time()

    # ---------- quảng cáo (test ads) ----------
    def handle_ad(self, expected=False, max_wait=45, min_wait=None):
        """Nếu đang có full-screen ad: chờ như người thật rồi đóng. Trả về True nếu đã xử lý ad."""
        d = self.d
        if expected:
            end = time.time() + 6
            while time.time() < end and not d.in_ad():
                time.sleep(0.5)
        if not d.in_ad():
            return False
        self.ads_seen += 1
        log("  ↳ quảng cáo (test) đang hiển thị, chờ đóng…")
        start = time.time()
        time.sleep(min_wait if min_wait is not None else random.uniform(6, 8))
        while d.in_ad() and time.time() - start < max_wait:
            root = d.dump(retries=0)
            closed = False
            if root is not None:
                for n in root.iter("node"):
                    desc = (n.get("content-desc", "") + " " + n.get("text", "")).lower()
                    rid = n.get("resource-id", "").lower()
                    if any(k in desc for k in CLOSE_WORDS) or "close" in rid:
                        c = d._center(n)
                        if c:
                            d.tap(*c)
                            closed = True
                            break
            if not closed and time.time() - start > 32:
                d.back()     # test rewarded ad cho phép back sau khi hết thời gian
            time.sleep(2.5)
        if d.in_ad():
            d.back()
            time.sleep(1)
        human_pause(1.0, 2.0)
        return True

    def maybe_unlock_dialog(self):
        """Tính năng bị khoá VIP: xem rewarded ad để mở khoá tạm thời."""
        if self.d.exists("btn_watch_ad_unlock"):
            if self.watch_rewarded:
                log("  ↳ mở khoá bằng rewarded ad")
                self.d.tap_id("btn_watch_ad_unlock", fresh=False)
                self.handle_ad(expected=True)
            else:
                self.d.back()

    # ---------- điều hướng ----------
    def go_main(self):
        d = self.d
        for _ in range(6):
            self.handle_ad()
            if "MainActivity" in d.top_activity() and d.exists("gridFeatures"):
                return
            d.back()
            time.sleep(1.2)
        d.sh(f"am start -n {MAIN}")
        time.sleep(3)
        self.handle_ad()

    def open_card(self, rid):
        d = self.d
        # Thẻ có thể nằm ngoài màn: cuộn dọc (scrollView) và cuộn ngang (scrollExplore) để tìm
        moves = ["up", "down", "down", "left", "left", "right", "right", "right", "right"]
        for mv in moves:
            if d.exists(rid):
                break
            if mv in ("up", "down"):
                b = d.bounds("scrollView", fresh=False) or (0, int(d.h * .3), d.w, int(d.h * .9))
                x, y1, y2 = (b[0] + b[2]) // 2, b[1] + (b[3] - b[1]) * .75, b[1] + (b[3] - b[1]) * .25
                d.swipe(x, y1, x, y2) if mv == "down" else d.swipe(x, y2, x, y1)
            else:
                b = d.bounds("scrollExplore", fresh=False)
                if not b:
                    continue
                y = (b[1] + b[3]) // 2
                x1, x2 = b[0] + (b[2] - b[0]) * .85, b[0] + (b[2] - b[0]) * .15
                d.swipe(x1, y, x2, y) if mv == "left" else d.swipe(x2, y, x1, y)
            time.sleep(0.8)
        ok = d.tap_id(rid)
        if not ok:
            log(f"  ! không tìm thấy {rid}")
        time.sleep(1.5)
        self.handle_ad()
        self.maybe_unlock_dialog()
        return ok

    # ---------- kịch bản ----------
    def sc_home(self):
        d = self.d
        log("Home: lướt countdown, tử vi, lời chúc")
        b = d.bounds("vpCountdown")
        if b:
            y = (b[1] + b[3]) // 2
            d.swipe(b[2] - 80, y, b[0] + 80, y)
            human_pause(1.5, 3)
            d.swipe(b[0] + 80, y, b[2] - 80, y)
        human_pause()
        if self.open_card("cardHoroscope"):
            human_pause(3, 6)
            d.scroll_in("design_bottom_sheet", 1)
            d.tap_id("btnCloseHoroscope") or d.back()
        if self.open_card("cardWishes"):
            human_pause(3, 5)
            if random.random() < 0.5:
                d.tap_id("btnCopyWish1")
            d.tap_id("btnCloseWishes") or d.back()

    def sc_settings(self):
        d = self.d
        log("Cài đặt")
        if d.tap_id("btnSettings"):
            human_pause(2, 3)
            if random.random() < 0.5:
                d.tap_id("switchSound")
                human_pause()
                d.tap_id("switchSound")
            d.tap_id("btnCloseSettings") or d.back()

    def sc_music(self):
        d = self.d
        log("Chọn nhạc")
        if not d.tap_id("btnMusicToggle"):
            return
        time.sleep(1.5)
        d.scroll_in("rvSongs", 1)
        d.tap_inside("rvSongs", 0.5, random.uniform(0.2, 0.6))
        human_pause(4, 8)                          # nghe thử, banner hiển thị
        d.back()

    def sc_customs(self):
        d = self.d
        log("Phong tục")
        if not self.open_card("cardCustoms"):
            return
        time.sleep(1.5)
        d.tap_id(random.choice(["chipBeforeTet", "chipEve", "chipDuringTet", "chipAfterTet"]))
        d.tap_id("chipAll")
        d.scroll_in("rvCustoms", 2)
        if d.tap_inside("rvCustoms", 0.5, 0.15):
            human_pause(4, 8)
            d.back()
        human_pause()
        d.back()

    def sc_photos(self):
        d = self.d
        log("Ảnh Tết")
        if not self.open_card("cardTetPhotos"):
            return
        time.sleep(1.5)
        d.scroll_in("rvPhotos", 2)
        if d.tap_inside("rvPhotos", 0.25, 0.15):
            time.sleep(1.5)
            for _ in range(random.randint(1, 3)):
                d.swipe(d.w * 0.85, d.h * 0.5, d.w * 0.15, d.h * 0.5)
                human_pause(2, 4)
            d.back()
        human_pause()
        d.back()

    def sc_card_maker(self):
        d = self.d
        log("Tạo thiệp")
        if not self.open_card("cardCardMaker"):
            return
        time.sleep(2.5)
        if d.tap_id("btnChangeBg"):
            time.sleep(1.2)
            d.tap_inside("rvBackgrounds", random.uniform(0.15, 0.85), 0.2)
            self.maybe_unlock_dialog()
            d.tap_id("btnCloseBgSheet") if d.exists("btnCloseBgSheet") else None
        if d.tap_id("btnEditWish"):
            time.sleep(1.2)
            d.tap_id(random.choice(["chipWish1", "chipWish2", "chipWish3"]))
            d.tap_id(random.choice(["btnAlignLeft", "btnAlignCenter", "btnAlignRight"]))
            d.tap_id("btnCloseSheet") or d.back()
        if d.tap_id("btnAddSticker"):
            time.sleep(1.2)
            d.tap_inside("rvStickers", random.uniform(0.15, 0.85), 0.15)
            self.maybe_unlock_dialog()
            d.tap_id("btnCloseStickerSheet") if d.exists("btnCloseStickerSheet") else None
        if random.random() < 0.6 and d.tap_id("btnDownload"):
            time.sleep(2.5)
            self.handle_ad()
            d.tap_id("btnDismissSavedCard") or d.tap_id("btnCloseSavedSheet")
        d.back()
        time.sleep(1)
        self.handle_ad()

    def sc_lucky_wheel(self):
        d = self.d
        log("Vòng quay lì xì")
        if not self.open_card("cardLuckyWheel"):
            return
        time.sleep(1.5)
        for i in range(random.randint(2, 4)):
            if self.left() < 15:
                break
            if not d.tap_id("btnSpin", use_cache=True):
                break
            time.sleep(random.uniform(6, 8))
            if d.wait_for("btnSpinAgain", 6):
                human_pause(1.5, 3)
                d.tap_id("btnSpinAgain", fresh=False) if random.random() < 0.5 else d.back()
            self.handle_ad(expected=True)        # interstitial có thể ra sau khi đóng kết quả
        d.back()

    def sc_bau_cua(self):
        d = self.d
        log("Bầu Cua")
        if not self.open_card("cardOption2"):
            return
        time.sleep(2)
        slots = ["slotNai", "slotBau", "slotGa", "slotCa", "slotCua", "slotTom"]
        for _ in range(random.randint(2, 4)):
            if self.left() < 20:
                break
            d.tap_id(random.choice(["chip5", "chip10", "chip20"]))
            for s in random.sample(slots, random.randint(1, 3)):
                for _ in range(random.randint(1, 3)):
                    d.tap_id(s, fresh=False, use_cache=True, pause=False)
                    time.sleep(0.3)
            human_pause()
            d.tap_id("btnMainAction")            # lắc
            time.sleep(3)
            if not d.exists("btnContinue"):
                d.tap_id("btnMainAction")        # mở bát
                time.sleep(3)
            if d.wait_for("btnContinue", 5):
                human_pause(1.5, 3)
                d.tap_id("btnContinue", fresh=False)
            self.handle_ad(expected=True)
            self.maybe_unlock_dialog()
        d.back()

    def sc_wishing_tree(self):
        d = self.d
        log("Cây điều ước")
        if not self.open_card("cardOption3"):
            return
        time.sleep(2.5)
        b = d.bounds("treeBranchesCanvas")
        if b:
            d.tap(random.randint(b[0] + 100, b[2] - 100), random.randint(b[1] + 150, b[3] - 150))
            human_pause(2, 4)
            if not d.exists("btnWriteWish"):
                d.back()
        if random.random() < 0.7 and d.tap_id("btnWriteWish"):
            time.sleep(1.2)
            d.tap_id("etWishContent")
            d.text(random.choice(["Chuc ca nha binh an", "Nam moi van su nhu y", "Hoc gioi thi do"]))
            d.sh("input keyevent KEYCODE_ESCAPE")
            human_pause()
            d.tap_id(random.choice(["chipHealth", "chipCareer", "chipLove", "chipStudy", "chipFamily"]))
            d.tap_id("btnHangWish") or d.back()
            time.sleep(2)
            self.handle_ad()
        d.back()

    def sc_dap_chuot(self):
        d = self.d
        log("Đập Chuột")
        if not self.open_card("cardOption5"):
            return
        time.sleep(2)
        for game in range(2):
            if self.left() < 45 or not d.tap_id("btnStart", use_cache=True, pause=False):
                break
            started = time.time()
            time.sleep(3.2)                       # đếm ngược 3-2-1
            holes = [d.bounds(f"hole{i}", fresh=(i == 0)) for i in range(9)]
            holes = [h for h in holes if h]
            revived = False
            self._taps = 0
            last_hit = {}
            end = time.time() + 90
            # Ván 60s (+10s khi hồi sinh). Ngừng đập trước khi hết giờ: chạm vào lớp phủ
            # "Hết giờ" ngoài thẻ sẽ bị tính là bỏ qua hồi sinh.
            play_until = started + 3 + 60 - 1.0
            last_check = 0
            while time.time() < end and holes:
                if time.time() >= play_until:
                    time.sleep(0.4)
                    last_check = 0           # chờ thẻ hồi sinh / kết quả, kiểm tra liên tục
                else:
                    # Nhìn màn hình như người chơi: đập chuột, né pháo (bom -15 điểm)
                    self._whack_once(holes, last_hit)
                if time.time() - last_check < 2.5:
                    continue
                last_check = time.time()
                d.dump(retries=0)
                if d.exists("btnRevive", fresh=False) and not revived:
                    revived = True
                    if self.watch_rewarded and random.random() < 0.7:
                        log("  ↳ hồi sinh +10s (rewarded)")
                        d.tap_id("btnRevive", fresh=False, pause=False)
                        self.handle_ad(expected=True, min_wait=2)
                        play_until = time.time() + 10 - 0.7
                        continue
                    log("  ↳ bỏ qua hồi sinh")
                    d.tap_id("btnReviveSkip", fresh=False)
                if d.exists("btnPlayAgain", fresh=False):
                    break
            score = d.node("tvResultScore")
            log(f"  ↳ đập {self._taps} lần, điểm: {score.get('text') if score is not None else '?'}")
            if not d.wait_for("btnPlayAgain", 10):
                break
            human_pause(2, 4)
            if self.watch_rewarded and d.exists("btnDoubleCoins") and random.random() < 0.6:
                log("  ↳ x2 xu (rewarded)")
                d.tap_id("btnDoubleCoins", fresh=False)
                self.handle_ad(expected=True)
                human_pause()
            again = game == 0 and self.left() > 60 and random.random() < 0.6
            d.tap_id("btnPlayAgain" if again else "btnExitResult")
            self.handle_ad(expected=True)        # DAP_CHUOT_BREAK
            if not again:
                break
            time.sleep(1.5)
        d.back()

    def _whack_once(self, holes, last_hit):
        img = self.d.u.screenshot()
        now = time.time()
        for b in holes:
            if now - last_hit.get(b, 0) < 0.6:          # chuột vừa bị đập còn đang hoạt cảnh
                continue
            if mole_in_hole(img, b) == "mole" and random.random() < 0.75:   # người thật hay trượt/chậm
                last_hit[b] = now
                time.sleep(random.uniform(0.05, 0.2))   # thời gian phản xạ
                self.d.tap((b[0] + b[2]) // 2 + random.randint(-30, 30),
                           int(b[1] + (b[3] - b[1]) * random.uniform(0.66, 0.78)))
                self._taps += 1

    def _oaq_geometry(self):
        b = self.d.bounds("boardView")
        if not b:
            return None
        d = self.d
        w, h = b[2] - b[0], b[3] - b[1]
        side, zone = d.dp(4), d.dp(56)
        board_w = w - side * 2
        board_h = max(min(h - zone * 2, board_w * 0.85), d.dp(120))
        top = (h - board_h) / 2
        frame = (side, top, side + board_w, top + board_h)
        inner_l = frame[0] + d.dp(4 + 5 + 7)
        inner_r = frame[2] - d.dp(4 + 5 + 7)
        inner_t = frame[1] + d.dp(4 + 5 + 8)
        inner_b = frame[3] - d.dp(4 + 5 + 8)
        unit = (inner_r - inner_l) / 7.3
        quan_w = unit * 1.15
        gap_x, gap_y = d.dp(4), d.dp(8)
        row_h = (inner_b - inner_t - gap_y) / 2
        dan_w = (inner_r - inner_l - quan_w * 2 - gap_x * 2) / 5
        pits = []
        for col in range(5):   # hàng dưới = ô 0..4 của người chơi
            cx = inner_l + quan_w + gap_x + col * dan_w + dan_w / 2
            cy = inner_t + row_h + gap_y + row_h / 2
            pits.append((b[0] + cx, b[1] + cy))
        arrow_r = d.dp(21)
        spread = arrow_r * 1.25
        min_x = arrow_r + spread + d.dp(2)
        arrow_y = b[1] + frame[3] + d.dp(30)

        def arrows(pit_x):
            cx = min(max(pit_x - b[0], min_x), w - min_x) + b[0]
            return (cx - spread, arrow_y), (cx + spread, arrow_y)
        return pits, arrows

    def sc_o_an_quan(self):
        d = self.d
        log("Ô Ăn Quan (vs máy)")
        if not self.open_card("cardOption4"):
            return
        time.sleep(2)
        if d.wait_for("btnModeAI", 5):
            d.tap_id("chipDiffEasy", fresh=False)
            d.tap_id("btnModeAI")
        time.sleep(4)                             # intro overlay
        geo = self._oaq_geometry()
        if not geo:
            d.back()
            return
        pits, arrows = geo
        hint_used = 0
        end = min(time.time() + 100, self.deadline - 10)
        while time.time() < end:
            d.dump(retries=0)
            if d.exists("btnReplayGame", fresh=False):
                human_pause(2, 3)
                if self.watch_rewarded and d.exists("btnRewarded", fresh=False) and random.random() < 0.6:
                    log("  ↳ rewarded trên thẻ kết quả")
                    d.tap_id("btnRewarded", fresh=False)
                    self.handle_ad(expected=True)
                d.back()
                self.handle_ad(expected=True)    # OAN_QUAN_BREAK
                break
            if hint_used < 2 and random.random() < 0.15:
                hint_used += 1
                d.tap_id("btnHint", fresh=False, use_cache=True)
                self.handle_ad(expected=hint_used > 1)   # gợi ý đầu miễn phí, sau đó rewarded
                self.maybe_unlock_dialog()
            px, py = random.choice(pits)
            d.tap(px, py)
            time.sleep(0.6)
            left_a, right_a = arrows(px)
            d.tap(*random.choice([left_a, right_a]))
            time.sleep(random.uniform(4, 7))      # animation rải quân + lượt của máy
        if d.exists("btnNewGame") and not d.exists("btnReplayGame", fresh=False):
            d.tap_id("btnNewGame", fresh=False)  # bỏ ván giữa chừng -> có thể ra interstitial
            self.handle_ad(expected=True)
        d.back()
        time.sleep(1)
        if d.exists("btnCloseMode"):
            d.tap_id("btnCloseMode", fresh=False)
        d.back()

    SCENARIOS = {
        "customs": "sc_customs", "photos": "sc_photos", "music": "sc_music",
        "cardmaker": "sc_card_maker", "wheel": "sc_lucky_wheel", "baucua": "sc_bau_cua",
        "wishtree": "sc_wishing_tree", "dapchuot": "sc_dap_chuot", "oanquan": "sc_o_an_quan",
        "settings": "sc_settings",
    }

    def run(self, only=None):
        names = only or list(self.SCENARIOS)
        random.shuffle(names)
        self.go_main()
        self.sc_home()
        for name in names:
            if self.left() < 20:
                break
            try:
                getattr(self, self.SCENARIOS[name])()
            except Exception as e:      # một màn lỗi không làm hỏng cả phiên
                log(f"  ! {name} lỗi: {e}")
            self.go_main()
            human_pause(1, 3)
        # còn thời gian thì lướt home cho đủ phiên
        while self.left() > 5:
            self.d.scroll_in("scrollView", 1)
            time.sleep(min(5, max(0, self.left())))


def ensure_debug_build(dev):
    info = dev.sh(f"dumpsys package {PKG}")
    if "versionName" not in info:
        sys.exit(f"Chưa cài {PKG} trên thiết bị.")
    flags = re.search(r"pkgFlags=\[([^\]]*)\]", info) or re.search(r"flags=\[([^\]]*)\]", info)
    if not flags or "DEBUGGABLE" not in flags.group(1):
        sys.exit("Từ chối chạy: bản cài đặt không phải debug. Script chỉ dùng với quảng cáo test "
                 "(./gradlew installDebug). Tự động hoá quảng cáo thật vi phạm chính sách AdMob.")


def main():
    ap = argparse.ArgumentParser(description="Mô phỏng phiên người dùng Chúc Tết 2027 (bản debug)")
    ap.add_argument("--serial", help="adb serial nếu cắm nhiều máy")
    ap.add_argument("--sessions", type=int, default=1)
    ap.add_argument("--min", type=int, default=180, help="thời lượng phiên tối thiểu (giây)")
    ap.add_argument("--max", type=int, default=300, help="thời lượng phiên tối đa (giây)")
    ap.add_argument("--gap", type=int, default=30, help="nghỉ giữa các phiên (giây)")
    ap.add_argument("--only", help="chỉ chạy các kịch bản, vd: dapchuot,oanquan. "
                                   "Có: " + ",".join(Session.SCENARIOS))
    ap.add_argument("--no-rewarded", action="store_true", help="không bấm các nút rewarded")
    ap.add_argument("--cold", action="store_true", help="force-stop app trước mỗi phiên")
    args = ap.parse_args()

    dev = Device(args.serial)
    ensure_debug_build(dev)
    only = [s.strip() for s in args.only.split(",")] if args.only else None
    if only and (bad := [s for s in only if s not in Session.SCENARIOS]):
        sys.exit(f"Kịch bản không hợp lệ: {bad}")

    for i in range(args.sessions):
        duration = random.randint(args.min, args.max)
        log(f"=== Phiên {i + 1}/{args.sessions}: {duration}s ===")
        if not dev.wake():
            end = time.time() + 120
            while time.time() < end and "mDreamingLockscreen=true" in dev.sh("dumpsys window | grep mDreamingLockscreen"):
                time.sleep(3)
            if "mDreamingLockscreen=true" in dev.sh("dumpsys window | grep mDreamingLockscreen"):
                sys.exit("Thiết bị vẫn khoá sau 2 phút, dừng. Tắt khoá màn hình trên máy test để chạy tự động.")
        if args.cold:
            dev.sh(f"am force-stop {PKG}")
        dev.sh(f"am start -n {MAIN}")
        time.sleep(4)
        s = Session(dev, duration, watch_rewarded=not args.no_rewarded)
        start = time.time()
        s.run(only)
        dev.sh("input keyevent KEYCODE_HOME")    # đưa app xuống nền như người dùng thoát
        log(f"=== Xong phiên {i + 1}: {int(time.time() - start)}s, {s.ads_seen} quảng cáo test ===")
        if i < args.sessions - 1:
            time.sleep(args.gap)


if __name__ == "__main__":
    main()

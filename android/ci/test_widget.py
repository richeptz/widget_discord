"""วาง widget บนหน้าจอหลักของ Android จำลอง แล้วเช็กข้อความที่แสดง (ใช้ข้อมูลสมมติทั้งหมด)"""
import json, os, re, struct, subprocess, sys, time, zlib

OUT, WWW = '/tmp/out', '/tmp/www'
APK = 'android/app/build/outputs/apk/release/app-release.apk'
BASE = 'http://10.0.2.2:8000'
os.makedirs(OUT, exist_ok=True)
os.makedirs(WWW, exist_ok=True)


def png(name, top, bottom, n=128):
    raw = b''.join(b'\0' + bytes(top if y < n // 2 else bottom) * n for y in range(n))
    chunk = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    with open(f'{WWW}/{name}', 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', n, n, 8, 2, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b''))


def write_data(extra=0, private=False, slow=''):
    people = [
        dict(username='Mango', status='online', game={'name': 'Path of Exile 2'}, avatar_url=f'{BASE}/a.png', channel_id='101'),
        dict(username='มะลิ', status='idle', avatar_url=f'{BASE}/b.png', channel_id='101'),
        dict(username='Abbott', status='online', avatar_url=f'{BASE}/missing.png', game={'name': 'Heartopia'}),
        dict(username='Zed with a very long display name that must not wrap', status='dnd', avatar_url=f'{BASE}/a.png',
             game={'name': 'A game with an extremely long title: Deluxe Edition'}),
        dict(username='TestBot', status='online', avatar_url=f'{BASE}/b.png', channel_id='101'),
    ] + [dict(username=f'User{i:02}', status='idle', avatar_url=f'{BASE}/slow-{slow}-{i}.png' if slow else f'{BASE}/{"ab"[i % 2]}.png',
              **({'channel_id': '999'} if private and i == 0 else {})) for i in range(extra)]
    with open(f'{WWW}/widget.json', 'w') as f:
        json.dump(dict(name='6AM', presence_count=len(people), channels=[
            dict(id='103', name='ห้องพักผ่อน', position=3), dict(id='101', name='Heartopia', position=1),
            dict(id='102', name='ห้องนั่งเล่น', position=2)], members=people), f)


def adb(*a):
    return subprocess.run(['adb', *a], capture_output=True, timeout=60).stdout


def shot(name):
    with open(f'{OUT}/{name}.png', 'wb') as f:
        f.write(adb('exec-out', 'screencap', '-p'))


def nodes():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    xml = adb('exec-out', 'cat', '/sdcard/ui.xml').decode('utf8', 'replace')
    found = []
    for tag in re.findall(r'<node [^>]*>', xml):
        get = lambda k: (re.search(rf' {k}="([^"]*)"', tag) or [0, ''])[1]
        b = [int(x) for x in re.findall(r'\d+', get('bounds'))]
        found.append((get('text'), get('content-desc'), get('resource-id'), b))
    return found


def tap(pattern, tries=6):
    for _ in range(tries):
        for text, desc, rid, b in nodes():
            if re.search(pattern, text, re.I) or re.search(pattern, desc, re.I):
                adb('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
                return True
        time.sleep(2)
    return False


def texts():
    return [t for t, *_ in nodes() if t]


def to_widget():
    """หน้าจอหลักเด้งกลับหน้าแรกเมื่อธีมเครื่องเปลี่ยน (เช่น เปิดโหมดประหยัดแบต) ให้เลื่อนกลับไปหน้าที่มี widget"""
    w, h = (int(x) for x in re.findall(rb'(\d+)x(\d+)', adb('shell', 'wm', 'size'))[-1])
    for _ in range(4):
        if any(desc == 'รีเฟรช' for _, desc, *_ in nodes()):
            return
        adb('shell', 'input', 'swipe', str(w * 9 // 10), str(h // 2), str(w // 10), str(h // 2), '200')
        time.sleep(2)


def wait_for(pattern, tries=8):
    seen = []
    for _ in range(tries):
        seen = texts()
        if any(re.search(pattern, t) for t in seen):
            return seen
        time.sleep(2)
    return seen


png('a.png', (255, 159, 92), (107, 74, 126))
png('b.png', (92, 108, 214), (61, 214, 140))
write_data()
# เหมือน http.server แต่ไฟล์ชื่อ slow-* ตอบช้ามาก (จำลองรูปโปรไฟล์ที่โหลดไม่เสร็จสักที)
SERVER = f'''
import http.server, time
class H(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a): super().__init__(*a, directory={WWW!r})
    def do_GET(self):
        if '/slow-' in self.path: time.sleep(20)
        try: super().do_GET()
        except OSError: pass
http.server.ThreadingHTTPServer(('', 8000), H).serve_forever()
'''
server = subprocess.Popen([sys.executable, '-c', SERVER],
                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
time.sleep(1)
log, failed = [], []


def check(label, ok, detail=''):
    log.append(f'{"PASS" if ok else "FAIL"} {label} {detail}')
    if not ok:
        failed.append(label)


try:
    # เครื่องจำลองที่เพิ่งบูตอาจขึ้น "Pixel Launcher isn't responding" ให้รอจนนิ่งก่อนติดตั้งแอป
    calm = 0
    for _ in range(20):
        adb('shell', 'input', 'keyevent', 'KEYCODE_HOME')
        if any("responding" in t for t in texts()):
            log.append('launcher not responding before install')
            tap('^wait$', 1)
            calm = 0
        else:
            calm += 1
        if calm == 4:
            break
        time.sleep(4)
    log.append(adb('install', '-r', APK).decode())
    adb('logcat', '-c')
    adb('shell', 'am', 'start', '-W', '-n', 'io.github.richeptz.sixam/.MainActivity')
    seen = wait_for('Mango')
    time.sleep(2)
    shot('1-app')
    has = lambda want: any(want in t for t in seen)
    check('app shows rooms', has('Heartopia') and has('ห้องพักผ่อน') and has('Mango'))
    check('app list starts collapsed', not has('Abbott'))
    tap('^ออนไลน์ — 4 คน')
    seen = wait_for('Abbott')
    check('app list expands', has('Abbott'))
    shot('2-app-expanded')

    check('tap add button', tap('widget ลงหน้าจอหลัก'))
    time.sleep(3)
    check('confirm dialog', tap(r'^add( to home screen| automatically)?$'))
    time.sleep(3)
    adb('shell', 'input', 'keyevent', 'KEYCODE_HOME')
    seen = wait_for('Mango')
    time.sleep(2)
    seen = texts()
    shot('3-collapsed')
    log.append('texts: ' + ' | '.join(seen))
    for want in ('5 Online', 'อัปเดตเมื่อ', 'Heartopia', '2 คน', 'กำลังเล่น Path of Exile 2', 'มะลิ',
                 'ห้องนั่งเล่น', 'ห้องพักผ่อน', 'ว่าง', 'ออนไลน์ — 4 คน'):
        check('collapsed: ' + want, has(want))
    check('one Join per room', seen.count('Join') == 3, str(seen.count('Join')))
    check('collapsed by default', not has('Abbott'))

    # ขยาย รีเฟรช (ต้องยังขยายอยู่) แล้วย่อกลับ
    check('tap to expand', tap('^ออนไลน์ — 4 คน'))
    seen = wait_for('Abbott')
    check('expanded list', has('Abbott') and has('กำลังเล่น Heartopia'))
    time.sleep(1)
    shot('4-expanded')
    write_data(extra=95, private=True)
    check('tap refresh', tap('^รีเฟรช$'))
    seen = wait_for('100 Online')
    time.sleep(2)
    seen = texts()
    check('100 members, still expanded', has('100 Online') and has('ออนไลน์ — 99 คน') and has('Abbott'))
    shot('5-hundred')
    check('tap to collapse', tap('^ออนไลน์ — 99 คน'))
    time.sleep(2)
    seen = texts()
    check('collapsed again', has('Mango') and not has('Abbott'))

    # กดรีเฟรชแล้วตัวเลขต้องเปลี่ยนจริง ในสภาพที่เจอบนมือถือจริง
    def refresh_shows(label, extra):
        write_data(extra=extra)
        to_widget()
        check(f'{label}: tap refresh', tap('^รีเฟรช$'))
        want = f'{extra + 5} Online'
        seen = wait_for(want)
        check(f'{label}: shows {want}', any(want in t for t in seen), ' | '.join(seen[:4]))
        time.sleep(1)
        top = adb('shell', 'dumpsys', 'activity', 'activities').decode('utf8', 'replace')
        top = (re.search(r'topResumedActivity=.*', top) or ['?'])[0]
        check(f'{label}: back on home screen', 'launcher' in top.lower(), top[:120])

    time.sleep(45)
    refresh_shows('app idle in background', 10)

    adb('root')
    time.sleep(3)
    adb('wait-for-device')
    write_data(extra=20, slow='x')
    check('slow pictures: tap refresh', tap('^รีเฟรช$'))
    time.sleep(4)
    saved = adb('shell', 'cat', '/data/data/io.github.richeptz.sixam/shared_prefs/widget.xml').decode('utf8', 'replace')
    check('slow pictures: numbers do not wait', 'slow-x-' in saved, f'{len(saved)} bytes')
    shot('5b-slow-pictures')
    time.sleep(12)

    adb('shell', 'dumpsys', 'battery', 'unplug')
    adb('shell', 'cmd', 'power', 'set-mode', '1')
    time.sleep(10)
    log.append('battery saver: ' + adb('shell', 'settings', 'get', 'global', 'low_power').decode().strip())
    refresh_shows('battery saver', 30)
    shot('5c-battery-saver')
    with open(f'{OUT}/battery-saver.txt', 'wb') as f:
        for service in ('jobscheduler', 'netpolicy'):
            f.write(adb('shell', 'dumpsys', service))
        f.write(adb('logcat', '-d', '-s', '6AM:*'))
    adb('shell', 'cmd', 'power', 'set-mode', '0')
    adb('shell', 'dumpsys', 'battery', 'reset')

    adb('shell', 'svc', 'wifi', 'disable')
    adb('shell', 'cmd', 'netpolicy', 'set', 'restrict-background', 'true')
    time.sleep(15)
    refresh_shows('data saver', 40)
    shot('5d-data-saver')
    adb('shell', 'cmd', 'netpolicy', 'set', 'restrict-background', 'false')
    adb('shell', 'svc', 'wifi', 'enable')
    time.sleep(15)
    refresh_shows('back to normal', 95)

    # เน็ตหลุดต้องยังเห็นข้อมูลเดิม และย่อ/ขยายได้โดยไม่ต่อเน็ต
    to_widget()
    server.terminate()
    server.wait()
    tap('^รีเฟรช$')
    seen = wait_for('เชื่อมต่อไม่ได้')
    check('offline message keeps data', has('เชื่อมต่อไม่ได้') and has('100 Online') and has('Mango'))
    shot('6-offline')

    # Join ต้องเปิดลิงก์ของห้องที่กดจริง
    for room, channel in (('Heartopia', '101'), ('ห้องนั่งเล่น', '102')):
        check(f'tap Join {room}', tap(f'^เข้าห้อง {room}$'))
        time.sleep(4)
        opened = adb('logcat', '-d', '-s', '6AM:I').decode('utf8', 'replace')
        url = f'https://discord.com/channels/1488832473503891488/{channel}'
        check(f'Join opens {url}', re.search(re.escape(url) + r'\s*$', opened, re.M) is not None)
        top = adb('shell', 'dumpsys', 'activity', 'activities').decode('utf8', 'replace')
        top = (re.search(r'topResumedActivity=.*', top) or ['?'])[0]
        check('another app came to the front', 'launcher' not in top.lower() and 'sixam' not in top, top[:120])
        shot(f'7-join-{channel}')
        # กด Home ครั้งเดียว ถ้ากดซ้ำตอนอยู่หน้าจอหลักแล้วจะเลื่อนไปหน้าแรกที่ไม่มี widget
        adb('shell', 'input', 'keyevent', 'KEYCODE_HOME')
        time.sleep(3)
except Exception as e:
    check('script', False, repr(e))
finally:
    crash = adb('logcat', '-d', '-s', '6AM:*', 'AndroidRuntime:E', 'AppWidgetHostView:*', 'RemoteViews:*').decode('utf8', 'replace')
    check('launcher ok after install', not any('responding' in t for t in texts()))
    check('no crash', 'FATAL EXCEPTION' not in crash)
    with open(f'{OUT}/result.txt', 'w') as f:
        f.write('\n'.join(log) + '\n\n' + crash[-8000:])
    print('\n'.join(log))
    server.kill()
sys.exit(1 if failed else 0)

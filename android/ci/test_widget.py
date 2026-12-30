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


def write_data(extra=0):
    people = [
        dict(username='Mango', status='online', game={'name': 'Path of Exile 2'}, avatar_url=f'{BASE}/a.png', channel_id='1'),
        dict(username='มะลิ', status='idle', avatar_url=f'{BASE}/b.png', channel_id='1'),
        dict(username='Abbott', status='dnd', avatar_url=f'{BASE}/missing.png', channel_id='404'),
        dict(username='A very long display name that must not wrap', status='online', avatar_url=f'{BASE}/a.png',
             game={'name': 'A game with an extremely long title: Deluxe Edition'}),
        dict(username='TestBot', status='online', avatar_url=f'{BASE}/b.png', channel_id='1'),
    ] + [dict(username=f'User{i:02}', status='idle', avatar_url=f'{BASE}/{"ab"[i % 2]}.png') for i in range(extra)]
    with open(f'{WWW}/widget.json', 'w') as f:
        json.dump(dict(name='6AM', presence_count=len(people), channels=[
            dict(id='2', name='Empty room', position=2), dict(id='1', name='Heartopia', position=1)], members=people), f)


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
server = subprocess.Popen([sys.executable, '-m', 'http.server', '8000', '-d', WWW],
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
    time.sleep(3)
    shot('1-app')
    check('tap add button', tap('widget ลงหน้าจอหลัก'))
    time.sleep(3)
    shot('2-dialog')
    check('confirm dialog', tap(r'^add( to home screen| automatically)?$'))
    time.sleep(3)
    adb('shell', 'input', 'keyevent', 'KEYCODE_HOME')
    seen = wait_for('Mango')
    time.sleep(2)
    shot('3-home')
    log.append('texts: ' + ' | '.join(seen))
    for want in ('5 Online', 'อัปเดตเมื่อ', 'Heartopia · 2 คน', 'Mango, มะลิ', 'ห้องส่วนตัว', 'คนออนไลน์ · 4 คน'):
        check(want, any(want in t for t in seen))

    # รีเฟรชแล้วรองรับสมาชิกจำนวนมาก
    write_data(extra=95)
    check('tap refresh', tap('^รีเฟรช$'))
    seen = wait_for('100 Online')
    check('100 members', any('100 Online' in t for t in seen) and any('คนออนไลน์' in t for t in seen))
    time.sleep(2)
    shot('4-hundred')

    # เน็ตหลุดต้องยังเห็นข้อมูลเดิม
    server.terminate()
    server.wait()
    tap('^รีเฟรช$')
    seen = wait_for('เชื่อมต่อไม่ได้')
    check('offline message keeps data', any('เชื่อมต่อไม่ได้' in t for t in seen) and any('100 Online' in t for t in seen))
    shot('5-offline')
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

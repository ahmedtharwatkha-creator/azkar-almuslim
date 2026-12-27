#!/usr/bin/env python3
"""مزامنة تلاوات قناة التليجرام مع صفحة «لعلّك ترضى».

- بيقرا البوستات الجديدة في القناة عن طريق بوت تليجرام (لازم يكون أدمن في القناة)
  وينزّل أي تلاوة (صوت / فويس / فيديو) في فولدر telawat/ بصيغة mp3.
- التلاوات القديمة: تتحوّل (Forward) من القناة للبوت في الشات الخاص فتتضاف. أي تحويل من غير القناة بيتساب.
- أي ملف mp3 يترفع يدوي في telawat/ بيتضاف للقائمة باسم الملف.
- أي ملف يتمسح من telawat/ بيختفي من القائمة.
القائمة: telawat/list.json  •  حالة البوت: telawat/state.json
"""
import json, os, re, shutil, subprocess, sys, tempfile, time, urllib.parse, urllib.request
from datetime import datetime, timezone, timedelta

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DIR = os.path.join(ROOT, 'telawat')
LIST = os.path.join(DIR, 'list.json')
STATE = os.path.join(DIR, 'state.json')
TOKEN = os.environ.get('TG_BOT_TOKEN', '').strip()
CHANNEL = os.environ.get('TG_CHANNEL', 'telawat_ahmed_tharwat').lstrip('@').lower()
API = 'https://api.telegram.org'
KSA = timezone(timedelta(hours=3))
AUDIO_EXT = ('.mp3',)


def jload(p, d):
    try:
        with open(p, encoding='utf-8') as f:
            return json.load(f)
    except Exception:
        return d


def jsave(p, o):
    with open(p, 'w', encoding='utf-8') as f:
        json.dump(o, f, ensure_ascii=False, indent=1)
        f.write('\n')


def tg(method, **params):
    q = urllib.parse.urlencode({k: (json.dumps(v) if isinstance(v, (list, dict)) else v) for k, v in params.items()})
    with urllib.request.urlopen(f'{API}/bot{TOKEN}/{method}?{q}', timeout=60) as r:
        j = json.load(r)
    if not j.get('ok'):
        raise RuntimeError(j.get('description', 'telegram error'))
    return j['result']


def clean_title(text):
    for line in (text or '').splitlines():
        line = re.sub(r'https?://\S+|t\.me/\S+|@\w+|#\S+', '', line).strip(' -–—|•:،.\t')
        if line:
            return line[:90]
    return ''


def probe_seconds(path):
    try:
        out = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', path],
                             capture_output=True, text=True, timeout=60).stdout.strip()
        return int(round(float(out)))
    except Exception:
        return 0


def to_mp3(src, dst, already_mp3):
    if already_mp3:
        shutil.copyfile(src, dst)
        return
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', src, '-vn', '-ac', '1', '-b:a', '96k', dst],
                   check=True, timeout=900)


def media_of(post):
    """يرجّع (file_id, size, duration, title_hint, is_mp3) أو None"""
    if post.get('audio'):
        a = post['audio']
        mp3 = (a.get('mime_type') == 'audio/mpeg') or (a.get('file_name', '').lower().endswith('.mp3'))
        hint = a.get('title') or os.path.splitext(a.get('file_name', ''))[0]
        return a['file_id'], a.get('file_size', 0), a.get('duration', 0), hint, mp3
    if post.get('voice'):
        a = post['voice']
        return a['file_id'], a.get('file_size', 0), a.get('duration', 0), '', False
    for k in ('video', 'video_note'):
        if post.get(k):
            a = post[k]
            return a['file_id'], a.get('file_size', 0), a.get('duration', 0), '', False
    d = post.get('document')
    if d and (d.get('mime_type', '').startswith(('audio/', 'video/'))):
        mp3 = d.get('mime_type') == 'audio/mpeg' or d.get('file_name', '').lower().endswith('.mp3')
        return d['file_id'], d.get('file_size', 0), 0, os.path.splitext(d.get('file_name', ''))[0], mp3
    return None


def from_channel(msg):
    """رسالة خاصة للبوت متحوّلة من القناة نفسها: يرجّعها كأنها البوست الأصلي، غير كده None"""
    o = msg.get('forward_origin') or {}
    chat = o.get('chat') or {}
    if o.get('type') != 'channel' or (chat.get('username') or '').lower() != CHANNEL:
        return None
    return {**msg, 'chat': chat, 'message_id': o['message_id'], 'date': o.get('date') or msg.get('date')}


def sync_bot(items, state):
    if not TOKEN:
        print('مفيش TG_BOT_TOKEN: هشتغل على الملفات المرفوعة يدوي بس')
        return
    by_id = {it.get('id'): it for it in items}
    offset = state.get('offset', 0)
    ups = tg('getUpdates', offset=offset, timeout=0, limit=100,
             allowed_updates=['channel_post', 'edited_channel_post', 'message'])
    for u in ups:
        state['offset'] = u['update_id'] + 1
        post = u.get('channel_post') or u.get('edited_channel_post') or from_channel(u.get('message') or {})
        if not post:
            continue
        chat = post.get('chat', {})
        if (chat.get('username') or '').lower() != CHANNEL:
            continue
        mid = f"tg{post['message_id']}"
        title = clean_title(post.get('caption') or post.get('text') or '')
        if mid in by_id:  # بوست اتعدّل: نحدّث العنوان بس
            if title and by_id[mid].get('t') != title:
                by_id[mid]['t'] = title
            continue
        m = media_of(post)
        if not m:
            continue
        fid, size, secs, hint, is_mp3 = m
        name = f'{mid}.mp3'
        if size and size > 20 * 1024 * 1024:
            state.setdefault('skipped', []).append({'id': mid, 'why': 'الملف أكبر من ٢٠ ميجا', 'at': int(time.time())})
            print('skip big', mid)
            continue
        try:
            fp = tg('getFile', file_id=fid)['file_path']
            with tempfile.TemporaryDirectory() as td:
                raw = os.path.join(td, 'in' + (os.path.splitext(fp)[1] or '.bin'))
                with urllib.request.urlopen(f'{API}/file/bot{TOKEN}/{urllib.parse.quote(fp)}', timeout=300) as r, open(raw, 'wb') as f:
                    shutil.copyfileobj(r, f)
                to_mp3(raw, os.path.join(DIR, name), is_mp3)
        except Exception as e:
            state.setdefault('skipped', []).append({'id': mid, 'why': str(e)[:120], 'at': int(time.time())})
            print('fail', mid, e)
            continue
        day = datetime.fromtimestamp(post.get('date', time.time()), KSA).strftime('%Y-%m-%d')
        it = {'id': mid, 't': title or hint or 'تلاوة', 'f': f'telawat/{name}', 'd': day,
              's': secs or probe_seconds(os.path.join(DIR, name)), 'n': post['message_id']}
        items.append(it)
        by_id[mid] = it
        print('added', mid, it['t'])
    state['skipped'] = state.get('skipped', [])[-30:]


def sync_folder(items):
    present = {f for f in os.listdir(DIR) if f.lower().endswith(AUDIO_EXT)}
    known = {os.path.basename(it['f']) for it in items}
    items[:] = [it for it in items if os.path.basename(it['f']) in present]
    for f in sorted(present - known):
        p = os.path.join(DIR, f)
        day = datetime.fromtimestamp(os.path.getmtime(p), KSA).strftime('%Y-%m-%d')
        t = re.sub(r'[_\-]+', ' ', os.path.splitext(f)[0]).strip() or 'تلاوة'
        items.append({'id': 'f-' + f, 't': t[:90], 'f': f'telawat/{f}', 'd': day, 's': probe_seconds(p)})
        print('added file', f)


def main():
    os.makedirs(DIR, exist_ok=True)
    data = jload(LIST, {'items': []})
    items = data.get('items', [])
    state = jload(STATE, {'offset': 0})
    before = json.dumps(items, ensure_ascii=False, sort_keys=True)
    try:
        sync_bot(items, state)
    except Exception as e:
        print('telegram error:', e, file=sys.stderr)
    sync_folder(items)
    items.sort(key=lambda it: (it.get('d', ''), it.get('n', 0)), reverse=True)
    if json.dumps(items, ensure_ascii=False, sort_keys=True) != before or not os.path.exists(LIST):
        jsave(LIST, {'channel': f'https://t.me/{CHANNEL}', 'items': items})
    if TOKEN:
        jsave(STATE, state)


if __name__ == '__main__':
    main()

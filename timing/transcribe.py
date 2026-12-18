"""Transcribe the Riyad as-Salihin chapter recordings with word timestamps.

Runs on GitHub's runners only (one shard per job). Output: timing/raw/NNNN.json with
{"d": duration, "w": [[start, end, word], ...]}. The per-hadith start times are worked
out afterwards from these words and the hadith texts in riyad.json.
"""
import json, os, subprocess, sys, time

from faster_whisper import WhisperModel

shard, shards = int(sys.argv[1]), int(sys.argv[2])
spec = open("timing/babs.txt").read().strip()
babs = list(range(1, 374)) if spec == "all" else [int(x) for x in spec.split(",") if x.strip()]
mine = [b for i, b in enumerate(babs) if i % shards == shard]
os.makedirs("timing/raw", exist_ok=True)

U1 = "https://archive.org/download/Riyad-us-saliheenAudiobook-/ar_Riad_Assalheen_Addreahem_{:04d}.mp3"
U2 = "https://archive.org/download/Riadh_Salihin_up-by-muslem/{:04d}.mp3"

model = WhisperModel(os.environ.get("WM", "small"), device="cpu", compute_type="int8", cpu_threads=os.cpu_count())
prompt = "رياض الصالحين. وعن أبي هريرة رضي الله عنه قال: قال رسول الله صلى الله عليه وسلم"

for n in mine:
    out = "timing/raw/%04d.json" % n
    if os.path.exists(out):
        continue
    f = "/tmp/%04d.mp3" % n
    ok = False
    for u in (U1.format(n), U2.format(n)):
        r = subprocess.run(["curl", "-sSfL", "--retry", "5", "--retry-delay", "5", "-o", f, u])
        if r.returncode == 0 and os.path.getsize(f) > 10000:
            ok = True
            break
    if not ok:
        print("download failed", n, flush=True)
        continue
    t0 = time.time()
    segs, info = model.transcribe(f, language="ar", beam_size=1, word_timestamps=True,
                                  vad_filter=True, condition_on_previous_text=False,
                                  initial_prompt=prompt)
    words = []
    for s in segs:
        for w in (s.words or []):
            words.append([round(w.start, 2), round(w.end, 2), w.word.strip()])
    json.dump({"d": round(info.duration, 1), "w": words}, open(out, "w"), ensure_ascii=False, separators=(",", ":"))
    os.remove(f)
    print("bab %d: %.0fs audio in %.0fs, %d words" % (n, info.duration, time.time() - t0, len(words)), flush=True)

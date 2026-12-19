"""Offline generator for the dedicated Doomer (lo-fi Russian/post-punk baritone) voice bank.

Uses Chen Wang's CC BY-SA audio-cmn recordings with:
- Simplified open CV units (keeps fuzzy Animal-Crossing/mumbled articulation, NOT clear Mandarin)
- Deep baritone pitch shift (0.80x) for brooding, world-weary Russian Doomer register
- Slower, heavier syllable duration + trimmed bright consonants + muffled lo-fi band-pass (70-2100 Hz)
- Slight pitch flattening inside each unit for deadpan melancholic delivery
"""
import sys
from pathlib import Path

tools = Path(".test-output/audio-tools").resolve()
if tools.exists() and str(tools) not in sys.path:
    sys.path.insert(0, str(tools))

import numpy as np
import parselmouth as pm
import struct
import wave

source = Path(".test-output/audio-cmn-master/64k/syllabs")
dest = Path("android/assets/voice_doomer.bin")
rate = 24000
pitch_shift = 0.80      # Deep brooding Doomer baritone (~95-115 Hz)
neutral_shift = 0.75
keep_frac = 0.56        # Drop nasal codas / diphthongs so articulation stays mumbled & fuzzy
lead_ms = 14            # Slightly thicker soft low consonant mumble
lp_hz = 2150            # Dark muffled lo-fi rainy-window cassette warmth
goal_dur = {0: 0.082, 1: 0.110, 2: 0.118, 3: 0.128, 4: 0.105}

CV_SET = sorted({
    "ba", "bi", "bu", "bo", "bei",
    "pa", "pi", "pu", "po", "pei",
    "ma", "mi", "mu", "mo", "mei",
    "da", "di", "du", "dou", "de",
    "ta", "ti", "tu", "tou", "te",
    "na", "ni", "nu", "nou", "ne",
    "la", "li", "lu", "lou", "le",
    "ga", "gu", "gou", "ge",
    "ka", "ku", "kou", "ke",
    "ha", "hu", "hou", "he",
    "jia", "ji", "ju", "jiu", "jie",
    "qia", "qi", "qu", "qiu", "qie",
    "xia", "xi", "xu", "xiu", "xie",
    "za", "zu", "zou", "ze",
    "ca", "cu", "cou", "ce",
    "sa", "su", "sou", "se",
    "ya", "yi", "yu", "you", "ye",
    "wa", "wu", "wo", "wei",
    "a", "e", "en",
})

def find_mp3(stem, tone):
    t = 1 if tone == 0 else tone
    base = "jv" if (stem == "ju" and t == 4) else stem
    cand = source / f"cmn-{base}{t}.mp3"
    if cand.exists():
        return cand
    for fallback in (1, 2, 4, 3):
        c = source / f"cmn-{stem}{fallback}.mp3"
        if c.exists():
            return c
    return None

def find_voicing_onset(samples, sr, thresh_ratio=0.22):
    win = int(sr * 0.012)
    hop = int(sr * 0.004)
    rms_list, zcr_list = [], []
    for i in range(0, len(samples) - win, hop):
        seg = samples[i:i + win]
        rms_list.append(np.sqrt(np.mean(seg ** 2)))
        zcr_list.append(np.mean(seg[:-1] * seg[1:] < 0))
    if not rms_list:
        return 0
    max_rms = max(rms_list)
    for idx, (r, z) in enumerate(zip(rms_list, zcr_list)):
        if r > max_rms * thresh_ratio and z < 0.16:
            return idx * hop
    return 0

def syllable(mp3, tone):
    snd = pm.Sound(str(mp3)).convert_to_mono().resample(rate)
    y = snd.values[0]
    above = np.flatnonzero(np.abs(y) > 0.04 * np.abs(y).max())
    if len(above) == 0:
        return np.zeros(int(rate * 0.08), dtype="<i2").tobytes()
    y = y[max(0, above[0] - 220):min(len(y), above[-1] + 220)]

    onset = find_voicing_onset(y, rate)
    y = y[max(0, onset - int(rate * lead_ms / 1000.0)):]

    if len(y) > int(rate * 0.08):
        y = y[:max(int(rate * 0.08), int(len(y) * keep_frac))]

    voiced = pm.Sound(y, rate)
    pitch = pitch_shift if tone != 0 else neutral_shift
    dur_sec = goal_dur[tone]
    # Flatten pitch variation slightly (~55%) for deadpan brooding Doomer delivery.
    try:
        manip = pm.praat.call(voiced, "To Manipulation", 0.01, 70, 500)
        pitch_tier = pm.praat.call(manip, "Extract pitch tier")
        pts = pm.praat.call(pitch_tier, "Get number of points")
        if pts >= 2:
            vals = [pm.praat.call(pitch_tier, "Get value at index", i) for i in range(1, pts + 1)]
            med = float(np.median(vals))
            times = [pm.praat.call(pitch_tier, "Get time from index", i) for i in range(1, pts + 1)]
            pm.praat.call(pitch_tier, "Remove points between", 0, voiced.duration + 1)
            for t, v in zip(times, vals):
                # Keep 42% of original tone contour + 58% flat melancholic anchor.
                flat_v = med * 0.58 + v * 0.42
                pm.praat.call(pitch_tier, "Add point", t, flat_v)
            pm.praat.call([manip, pitch_tier], "Replace pitch tier")
            voiced = pm.praat.call(manip, "Get resynthesis (overlap-add)")
    except Exception:
        pass

    factor = max(0.30, min(2.5, (dur_sec * pitch) / max(0.03, voiced.duration)))
    stretched = voiced.lengthen(70, 450, factor)
    shifted = stretched.resample(rate / pitch)
    # Dark muffled lo-fi filter (keeps warm chesty low-mids, rolls off crisp highs).
    shifted = pm.praat.call(shifted, "Filter (pass Hann band)", 65, lp_hz, 420)

    out = shifted.values[0].copy()
    max_len = int(rate * (dur_sec + 0.012))
    if len(out) > max_len:
        out = out[:max_len]

    rms = np.sqrt(np.mean(out ** 2))
    peak = np.abs(out).max()
    target_rms = 0.175 if tone != 0 else 0.135
    if rms > 1e-5 and peak > 1e-5:
        out *= min(target_rms / rms, 0.88 / peak)

    # Soft heavy fade-in/out for smooth melancholy mumble.
    fi = min(len(out) // 3, int(rate * 0.008))
    fo = min(len(out) // 2, int(rate * 0.028))
    if fi > 1:
        out[:fi] *= 0.5 - 0.5 * np.cos(np.linspace(0, np.pi, fi))
    if fo > 1:
        out[-fo:] *= 0.5 + 0.5 * np.cos(np.linspace(0, np.pi, fo))

    return (np.clip(out, -1.0, 1.0) * 32767).astype("<i2").tobytes()

units = {}
count = 0
with dest.open("wb") as out:
    for stem in CV_SET:
        for tone in (0, 1, 2, 3, 4):
            mp3 = find_mp3(stem, tone)
            if mp3 is None:
                continue
            name = f"{stem}{tone}"
            audio = syllable(mp3, tone)
            assert 500 < len(audio) < 16000, (name, len(audio))
            units[name] = audio
            out.write(struct.pack(">H", len(name)) + name.encode("ascii") + struct.pack(">I", len(audio)) + audio)
            count += 1

# Also render a quick test WAV matching the rainy-window Doomer vibe!
demo = ["ju4", "su4", "wo3", "ha1", "xia4", "-", "ba3", "zu4", "ji3", "jia1", "za4", "jie3", "tou2", "he2", "bei4", "zu3", "jiu1", "jia1"]
chunks = [b"\x00" * (int(rate * 0.12) * 2)]
for k in demo:
    if k == "-":
        chunks.append(b"\x00" * (int(rate * 0.42) * 2))
    else:
        chunks.append(units.get(k, units["a1"]))
        chunks.append(b"\x00" * (int(rate * 0.036) * 2))
chunks.append(b"\x00" * (int(rate * 0.25) * 2))
with wave.open(".test-output/doomer-sample.wav", "wb") as wf:
    wf.setnchannels(1); wf.setsampwidth(2); wf.setframerate(rate)
    wf.writeframes(b"".join(chunks))

print(f"Doomer bank: {count} units, {dest.stat().st_size} bytes")

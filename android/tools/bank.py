"""Offline voice-bank generator for 猫猫说 (fuzzy Animalese/kana-style kitten voice).

Inputs are Chen Wang's CC BY-SA audio-cmn Mandarin syllable recordings.
Inspired by moeru-ai/animalese-js (MIT), we reduce Mandarin syllables to a compact
set of open kana-like CV units while keeping all four Mandarin tones (+ derived neutral tone),
trim harsh unvoiced consonant onsets, drop nasal codas/diphthongs, shift pitch/formants
into a cute kitten register via Praat PSOLA, and apply gentle warmth filtering + fades.
"""
import sys
from pathlib import Path

tools = Path(".test-output/audio-tools").resolve()
if tools.exists() and str(tools) not in sys.path:
    sys.path.insert(0, str(tools))

import numpy as np
import parselmouth as pm
import struct

source = Path(".test-output/audio-cmn-master/64k/syllabs")
dest = Path("android/assets/voice.bin")
rate = 24000
pitch_shift = 1.96
neutral_shift = 1.58
keep_frac = 0.58
lead_ms = 10
lp_hz = 3800
goal_dur = {0: 0.055, 1: 0.068, 2: 0.075, 3: 0.078, 4: 0.066}

# Compact set of open CV syllables used by Speech.toKanaCv()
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
    # audio-cmn spells fourth-tone ju as jv4.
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
        return np.zeros(int(rate * 0.05), dtype="<i2").tobytes()
    y = y[max(0, above[0] - 200):min(len(y), above[-1] + 200)]

    # Trim harsh unvoiced consonant onset (keep just a soft hint).
    onset = find_voicing_onset(y, rate)
    y = y[max(0, onset - int(rate * lead_ms / 1000.0)):]

    # Drop nasal codas / diphthong off-glides, keeping the rounded vowel core.
    if len(y) > int(rate * 0.07):
        y = y[:max(int(rate * 0.07), int(len(y) * keep_frac))]

    voiced = pm.Sound(y, rate)
    pitch = pitch_shift if tone != 0 else neutral_shift
    dur_sec = goal_dur[tone]
    factor = max(0.25, min(2.5, (dur_sec * pitch) / max(0.03, voiced.duration)))
    fast = voiced.lengthen(95, 550, factor)
    shifted = fast.resample(rate / pitch)
    shifted = pm.praat.call(shifted, "Filter (pass Hann band)", 80, lp_hz, 500)

    out = shifted.values[0].copy()
    max_len = int(rate * (dur_sec + 0.008))
    if len(out) > max_len:
        out = out[:max_len]

    rms = np.sqrt(np.mean(out ** 2))
    peak = np.abs(out).max()
    target_rms = 0.17 if tone != 0 else 0.135
    if rms > 1e-5 and peak > 1e-5:
        out *= min(target_rms / rms, 0.88 / peak)

    # Soft raised-cosine blip envelope.
    fi = min(len(out) // 3, int(rate * 0.004))
    fo = min(len(out) // 2, int(rate * 0.020))
    if fi > 1:
        out[:fi] *= 0.5 - 0.5 * np.cos(np.linspace(0, np.pi, fi))
    if fo > 1:
        out[-fo:] *= 0.5 + 0.5 * np.cos(np.linspace(0, np.pi, fo))

    return (np.clip(out, -1.0, 1.0) * 32767).astype("<i2").tobytes()

count = 0
with dest.open("wb") as out:
    for stem in CV_SET:
        for tone in (0, 1, 2, 3, 4):
            mp3 = find_mp3(stem, tone)
            if mp3 is None:
                continue
            name = f"{stem}{tone}"
            audio = syllable(mp3, tone)
            assert 500 < len(audio) < 12000, (name, len(audio))
            out.write(struct.pack(">H", len(name)) + name.encode("ascii") + struct.pack(">I", len(audio)) + audio)
            count += 1

print(f"{count} simplified CV units, {dest.stat().st_size} bytes")

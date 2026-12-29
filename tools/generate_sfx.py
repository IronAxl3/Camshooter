#!/usr/bin/env python3
"""
Genera efectos de sonido tácticos sintetizados (.wav mono 16-bit 22050 Hz)
en app/src/main/res/raw/ usando únicamente la librería estándar de Python.

Uso:
    python3 tools/generate_sfx.py
"""
from pathlib import Path
import math
import random
import struct
import wave

SAMPLE_RATE = 22050
OUT_DIR = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"


def normalize_and_fade(samples, peak_db=-3.0, fade_ms=8.0):
    if not samples:
        return []
    peak = max(abs(s) for s in samples) or 1.0
    target = 10.0 ** (peak_db / 20.0)
    gain = target / peak
    fade_n = min(len(samples), int(SAMPLE_RATE * fade_ms / 1000.0))
    out = []
    n = len(samples)
    for i, s in enumerate(samples):
        v = s * gain
        if fade_n > 0 and i >= n - fade_n:
            v *= (n - i) / float(fade_n)
        out.append(max(-1.0, min(1.0, v)))
    return out


def write_wav(name, samples):
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / f"{name}.wav"
    data = normalize_and_fade(samples)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = struct.pack("<" + "h" * len(data), *(int(s * 32767) for s in data))
        wf.writeframes(frames)
    print(f"Generado: {path.relative_to(OUT_DIR.parent.parent.parent.parent)} ({len(data)} muestras)")


def lowpass(samples, alpha):
    out = []
    prev = 0.0
    for s in samples:
        prev = prev + alpha * (s - prev)
        out.append(prev)
    return out


def bandpass_ish(samples, hp_alpha, lp_alpha):
    out = []
    lp = 0.0
    hp = 0.0
    prev_in = 0.0
    for s in samples:
        hp = hp_alpha * (hp + s - prev_in)
        prev_in = s
        lp = lp + lp_alpha * (hp - lp)
        out.append(lp)
    return out


def add_click(buf, start_sec, freq=1400.0, dur_sec=0.025, amp=0.8):
    start = int(start_sec * SAMPLE_RATE)
    length = int(dur_sec * SAMPLE_RATE)
    for i in range(length):
        idx = start + i
        if idx >= len(buf):
            break
        t = i / SAMPLE_RATE
        env = math.exp(-t * 160.0)
        buf[idx] += amp * env * (
            math.sin(2.0 * math.pi * freq * t)
            + 0.4 * random.uniform(-1.0, 1.0)
        )


def make_pistol():
    dur = 0.22
    n = int(dur * SAMPLE_RATE)
    noise = [random.uniform(-1.0, 1.0) for _ in range(n)]
    filt = bandpass_ish(noise, 0.88, 0.45)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        snap = math.exp(-t * 48.0) * filt[i]
        punch = math.exp(-t * 55.0) * math.sin(2.0 * math.pi * (190.0 - 110.0 * min(t / 0.08, 1.0)) * t)
        tail = math.exp(-t * 18.0) * filt[i] * 0.28
        out.append(1.1 * snap + 0.9 * punch + tail)
    return out


def make_shotgun():
    dur = 0.48
    n = int(dur * SAMPLE_RATE)
    noise = [random.uniform(-1.0, 1.0) for _ in range(n)]
    boom_noise = lowpass(noise, 0.26)
    crack_noise = bandpass_ish(noise, 0.80, 0.55)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        crack = math.exp(-t * 28.0) * crack_noise[i] * 1.15
        boom = math.exp(-t * 14.0) * boom_noise[i] * 1.4
        sub = math.exp(-t * 20.0) * math.sin(2.0 * math.pi * (120.0 - 65.0 * min(t / 0.14, 1.0)) * t)
        out.append(crack + boom + 1.0 * sub)
    return out


def make_smg():
    dur = 0.12
    n = int(dur * SAMPLE_RATE)
    noise = [random.uniform(-1.0, 1.0) for _ in range(n)]
    filt = bandpass_ish(noise, 0.82, 0.58)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        pop = math.exp(-t * 85.0) * filt[i] * 1.25
        thump = math.exp(-t * 95.0) * math.sin(2.0 * math.pi * 240.0 * t) * 0.75
        out.append(pop + thump)
    return out


def make_rifle():
    dur = 0.42
    n = int(dur * SAMPLE_RATE)
    noise = [random.uniform(-1.0, 1.0) for _ in range(n)]
    crack = bandpass_ish(noise, 0.76, 0.62)
    tail_noise = lowpass(noise, 0.22)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        head = math.exp(-t * 36.0) * crack[i] * 1.45
        body = math.exp(-t * 26.0) * math.sin(2.0 * math.pi * (155.0 - 95.0 * min(t / 0.12, 1.0)) * t)
        echo = math.exp(-t * 8.5) * tail_noise[i] * 0.55
        out.append(head + 0.95 * body + echo)
    return out


def make_reload():
    dur = 0.36
    buf = [0.0] * int(dur * SAMPLE_RATE)
    add_click(buf, 0.02, freq=950.0, dur_sec=0.04, amp=0.9)
    add_click(buf, 0.07, freq=1500.0, dur_sec=0.02, amp=0.45)
    add_click(buf, 0.20, freq=1320.0, dur_sec=0.045, amp=1.0)
    add_click(buf, 0.25, freq=2100.0, dur_sec=0.028, amp=0.55)
    return buf


def make_empty():
    dur = 0.10
    buf = [0.0] * int(dur * SAMPLE_RATE)
    add_click(buf, 0.005, freq=2200.0, dur_sec=0.022, amp=1.0)
    add_click(buf, 0.032, freq=1350.0, dur_sec=0.015, amp=0.35)
    return buf


def make_switch():
    dur = 0.16
    buf = [0.0] * int(dur * SAMPLE_RATE)
    add_click(buf, 0.008, freq=620.0, dur_sec=0.035, amp=0.75)
    add_click(buf, 0.068, freq=1080.0, dur_sec=0.032, amp=0.85)
    return buf


def make_hit():
    dur = 0.09
    n = int(dur * SAMPLE_RATE)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 80.0)
        tone = math.sin(2.0 * math.pi * 2400.0 * t) + 0.5 * math.sin(2.0 * math.pi * 3800.0 * t)
        out.append(env * tone + 0.25 * math.exp(-t * 140.0) * random.uniform(-1.0, 1.0))
    return out


def make_headshot():
    dur = 0.34
    n = int(dur * SAMPLE_RATE)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        ding1 = math.exp(-t * 16.0) * math.sin(2.0 * math.pi * 1760.0 * t)
        ding2 = 0.0
        if t >= 0.045:
            t2 = t - 0.045
            ding2 = math.exp(-t2 * 11.0) * (
                math.sin(2.0 * math.pi * 2637.0 * t2)
                + 0.45 * math.sin(2.0 * math.pi * 3951.0 * t2)
            )
        tick = math.exp(-t * 150.0) * random.uniform(-1.0, 1.0) * 0.4
        out.append(0.8 * ding1 + 1.0 * ding2 + tick)
    return out


def make_damage():
    dur = 0.26
    n = int(dur * SAMPLE_RATE)
    noise = lowpass([random.uniform(-1.0, 1.0) for _ in range(n)], 0.14)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        thud = math.exp(-t * 18.0) * math.sin(2.0 * math.pi * (95.0 - 45.0 * min(t / 0.15, 1.0)) * t)
        rumble = math.exp(-t * 12.0) * noise[i] * 0.9
        out.append(1.1 * thud + rumble)
    return out


def main():
    random.seed(4207)
    write_wav("sfx_shot_pistol", make_pistol())
    write_wav("sfx_shot_shotgun", make_shotgun())
    write_wav("sfx_shot_smg", make_smg())
    write_wav("sfx_shot_rifle", make_rifle())
    write_wav("sfx_reload", make_reload())
    write_wav("sfx_empty", make_empty())
    write_wav("sfx_switch", make_switch())
    write_wav("sfx_hit", make_hit())
    write_wav("sfx_headshot", make_headshot())
    write_wav("sfx_damage", make_damage())


if __name__ == "__main__":
    main()

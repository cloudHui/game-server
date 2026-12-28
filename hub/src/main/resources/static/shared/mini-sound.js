/**
 * 休闲小游戏统一轻量音效工具（Web Audio API，零外部音频文件）
 * 常用接口：MiniSound.beep / slide / pop / hit / win / note / drum / piano / toggle
 */
(function (w) {
    'use strict';

    var ctx = null;
    var muted = false;

    function ac() {
        if (muted) return null;
        try {
            if (!ctx) ctx = new (w.AudioContext || w.webkitAudioContext)();
            if (ctx.state === 'suspended') ctx.resume();
            return ctx;
        } catch (e) {
            return null;
        }
    }

    function beep(freq, dur, wave, vol) {
        var c = ac();
        if (!c) return;
        var now = c.currentTime, d = dur || 0.1;
        var o = c.createOscillator(), g = c.createGain();
        o.type = wave || 'triangle';
        o.frequency.setValueAtTime(freq || 440, now);
        g.gain.setValueAtTime(vol || 0.14, now);
        g.gain.exponentialRampToValueAtTime(0.001, now + d);
        o.connect(g); g.connect(c.destination);
        o.start(now); o.stop(now + d + 0.02);
    }

    function slide(f1, f2, dur, wave) {
        var c = ac();
        if (!c) return;
        var now = c.currentTime, d = dur || 0.12;
        var o = c.createOscillator(), g = c.createGain();
        o.type = wave || 'sine';
        o.frequency.setValueAtTime(f1, now);
        o.frequency.exponentialRampToValueAtTime(f2, now + d);
        g.gain.setValueAtTime(0.16, now);
        g.gain.exponentialRampToValueAtTime(0.001, now + d);
        o.connect(g); g.connect(c.destination);
        o.start(now); o.stop(now + d + 0.02);
    }

    /** 乐器音色：marimba / piano / bell / synth */
    function note(freq, style, dur) {
        var c = ac();
        if (!c) return;
        var now = c.currentTime, d = dur || 0.32;
        var o = c.createOscillator(), g = c.createGain();
        if (style === 'synth') {
            o.type = 'sawtooth';
            var f = c.createBiquadFilter();
            f.type = 'lowpass';
            f.frequency.setValueAtTime(1400, now);
            o.connect(f); f.connect(g);
            g.gain.setValueAtTime(0.14, now);
            g.gain.exponentialRampToValueAtTime(0.001, now + d * 1.1);
            g.connect(c.destination);
            o.frequency.setValueAtTime(freq, now);
            o.start(now); o.stop(now + d * 1.2);
            return;
        }
        o.type = style === 'piano' ? 'triangle' : 'sine';
        if (style === 'bell') {
            var o2 = c.createOscillator(), g2 = c.createGain();
            o2.frequency.setValueAtTime(freq * 2.01, now);
            g2.gain.setValueAtTime(0.09, now);
            g2.gain.exponentialRampToValueAtTime(0.001, now + d * 1.3);
            o2.connect(g2); g2.connect(c.destination);
            o2.start(now); o2.stop(now + d * 1.35);
        }
        o.frequency.setValueAtTime(freq, now);
        g.gain.setValueAtTime(style === 'marimba' ? 0.28 : 0.22, now);
        g.gain.exponentialRampToValueAtTime(0.001, now + d * 1.4);
        o.connect(g); g.connect(c.destination);
        o.start(now); o.stop(now + d * 1.5);
    }

    /** 打击乐：kick / snare / hihat / clap */
    function drum(kind) {
        var c = ac();
        if (!c) return;
        var now = c.currentTime;
        if (kind === 'kick') {
            slide(150, 42, 0.15, 'sine');
            return;
        }
        var len = kind === 'hihat' ? 0.06 : 0.14;
        var buf = c.createBuffer(1, Math.floor(c.sampleRate * len), c.sampleRate);
        var data = buf.getChannelData(0);
        for (var i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;
        var src = c.createBufferSource();
        src.buffer = buf;
        var flt = c.createBiquadFilter();
        flt.type = kind === 'hihat' ? 'highpass' : 'bandpass';
        flt.frequency.setValueAtTime(kind === 'hihat' ? 6500 : (kind === 'clap' ? 1800 : 1200), now);
        var g = c.createGain();
        g.gain.setValueAtTime(kind === 'hihat' ? 0.16 : 0.25, now);
        g.gain.exponentialRampToValueAtTime(0.001, now + len);
        src.connect(flt); flt.connect(g); g.connect(c.destination);
        src.start(now);
    }

    /** 多谐波合成三角钢琴音色（传入 MIDI 音高 48~83） */
    function piano(midi, vel) {
        var c = ac();
        if (!c) return;
        var now = c.currentTime;
        var freq = 440 * Math.pow(2, (midi - 69) / 12);
        var master = c.createGain();
        var peak = (vel || 1) * 0.24;
        master.gain.setValueAtTime(0.001, now);
        master.gain.linearRampToValueAtTime(peak, now + 0.012);
        master.gain.exponentialRampToValueAtTime(peak * 0.35, now + 0.35);
        master.gain.exponentialRampToValueAtTime(0.0008, now + 1.55);

        var flt = c.createBiquadFilter();
        flt.type = 'lowpass';
        flt.frequency.setValueAtTime(Math.min(5500, freq * 6), now);
        flt.frequency.exponentialRampToValueAtTime(Math.max(500, freq * 1.8), now + 0.9);
        master.connect(flt); flt.connect(c.destination);

        [1, 2, 3].forEach(function (h, i) {
            var o = c.createOscillator(), g = c.createGain();
            o.type = i === 0 ? 'triangle' : 'sine';
            o.frequency.setValueAtTime(freq * h, now);
            g.gain.setValueAtTime(i === 0 ? 1 : (i === 1 ? 0.32 : 0.12), now);
            o.connect(g); g.connect(master);
            o.start(now); o.stop(now + 1.6);
        });
    }

    w.MiniSound = {
        beep: beep,
        slide: slide,
        note: note,
        drum: drum,
        piano: piano,
        pop: function (lv) { var b = 260 + (lv || 0) * 50; slide(b, b * 1.45, 0.11, 'sine'); },
        hit: function () { slide(180, 70, 0.14, 'sawtooth'); },
        win: function () {
            [523, 659, 784, 1046].forEach(function (f, i) {
                setTimeout(function () { beep(f, 0.16, 'triangle', 0.14); }, i * 85);
            });
        },
        setMuted: function (v) { muted = !!v; },
        isMuted: function () { return muted; },
        toggle: function () { muted = !muted; return !muted; }
    };
})(window);

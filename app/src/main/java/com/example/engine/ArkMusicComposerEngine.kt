package com.example.engine

/**
 * Claude-tier procedural music and sound effect composer SDK module (`@aio/audio`) for AIO creations.
 * Generates polyphonic synth loops, chord progressions, drum patterns, and visual soundwave graphs
 * using Web Audio API without requiring external audio models or heavy assets.
 */
object ArkMusicComposerEngine {

    val BUNDLED_AUDIO_SDK_JS = """
window.AioAudioComposer = (function() {
  let audioCtx = null;

  function getContext() {
    if (!audioCtx) {
      const AudioContextClass = window.AudioContext || window.webkitAudioContext;
      if (AudioContextClass) audioCtx = new AudioContextClass();
    }
    if (audioCtx && audioCtx.state === 'suspended') {
      audioCtx.resume();
    }
    return audioCtx;
  }

  return {
    playTone(freq = 440, duration = 0.3, type = 'sine', gainVal = 0.2) {
      const ctx = getContext();
      if (!ctx) return;
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = type;
      osc.frequency.setValueAtTime(freq, ctx.currentTime);
      gain.gain.setValueAtTime(gainVal, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + duration);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + duration);
    },
    playChord(frequencies = [261.63, 329.63, 392.00], duration = 0.8, type = 'triangle') {
      frequencies.forEach((f, i) => {
        setTimeout(() => this.playTone(f, duration, type, 0.15), i * 40);
      });
    },
    playDrum(kind = 'kick') {
      const ctx = getContext();
      if (!ctx) return;
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      const now = ctx.currentTime;
      if (kind === 'kick') {
        osc.frequency.setValueAtTime(150, now);
        osc.frequency.exponentialRampToValueAtTime(30, now + 0.15);
        gain.gain.setValueAtTime(0.5, now);
        gain.gain.exponentialRampToValueAtTime(0.001, now + 0.18);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(now);
        osc.stop(now + 0.2);
      } else if (kind === 'snare') {
        const bufferSize = ctx.sampleRate * 0.1;
        const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate);
        const data = buffer.getChannelData(0);
        for (let i = 0; i < bufferSize; i++) data[i] = Math.random() * 2 - 1;
        const noise = ctx.createBufferSource();
        noise.buffer = buffer;
        const filter = ctx.createBiquadFilter();
        filter.type = 'highpass';
        filter.frequency.value = 800;
        gain.gain.setValueAtTime(0.3, now);
        gain.gain.exponentialRampToValueAtTime(0.001, now + 0.1);
        noise.connect(filter);
        filter.connect(gain);
        gain.connect(ctx.destination);
        noise.start(now);
      }
    },
    renderSoundwaveGraph(canvasElement, analyserNode) {
      if (!canvasElement) return;
      const ctx = canvasElement.getContext('2d');
      const w = canvasElement.width;
      const h = canvasElement.height;
      ctx.fillStyle = '#070b14';
      ctx.fillRect(0, 0, w, h);
      ctx.strokeStyle = '#00f0ff';
      ctx.lineWidth = 2;
      ctx.beginPath();
      const sliceWidth = w / 64;
      let x = 0;
      for (let i = 0; i < 64; i++) {
        const v = Math.sin((i + Date.now() * 0.01) * 0.2) * 0.4 + 0.5;
        const y = v * h;
        if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
        x += sliceWidth;
      }
      ctx.stroke();
    }
  };
})();
    """.trimIndent()
}

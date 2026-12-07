package com.example.data

data class BuiltInTemplateSpec(
    val id: String,
    val title: String,
    val sourceFileName: String,
    val accentHex: String,
    val files: Map<String, String>
)

object BuiltInTemplates {

    val starterPackages: List<BuiltInTemplateSpec> = listOf(
        BuiltInTemplateSpec(
            id = "builtin_neon_aurora",
            title = "নিয়ন অরোরা ওয়েভ",
            sourceFileName = "neon_aurora.zip",
            accentHex = "#22D3EE",
            files = mapOf(
                "index.html" to """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
                      <link rel="stylesheet" href="style.css" />
                    </head>
                    <body>
                      <canvas id="aurora"></canvas>
                      <script src="app.js"></script>
                    </body>
                    </html>
                """.trimIndent(),
                "style.css" to """
                    * { margin: 0; padding: 0; box-sizing: border-box; }
                    html, body {
                      width: 100%;
                      height: 100%;
                      overflow: hidden;
                      background: radial-gradient(circle at 20% 20%, #0f1c38 0%, #070b14 60%, #04060c 100%);
                    }
                    canvas { display: block; width: 100vw; height: 100vh; }
                """.trimIndent(),
                "app.js" to """
                    const canvas = document.getElementById('aurora');
                    const ctx = canvas.getContext('2d');
                    let w = 0, h = 0, t = 0;
                    let pointer = { x: 0.5, y: 0.5, energy: 0 };

                    function resize() {
                      const dpr = Math.min(window.devicePixelRatio || 1, 2);
                      w = window.innerWidth;
                      h = window.innerHeight;
                      canvas.width = Math.floor(w * dpr);
                      canvas.height = Math.floor(h * dpr);
                      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
                    }
                    resize();
                    window.addEventListener('resize', resize);

                    const sparks = Array.from({ length: 42 }, () => ({
                      x: Math.random(),
                      y: Math.random(),
                      r: 1.2 + Math.random() * 2.4,
                      s: 0.0004 + Math.random() * 0.0011,
                      p: Math.random() * Math.PI * 2
                    }));

                    function onTouch(x, y) {
                      pointer.x = x / Math.max(w, 1);
                      pointer.y = y / Math.max(h, 1);
                      pointer.energy = 1.0;
                    }
                    window.addEventListener('pointerdown', e => onTouch(e.clientX, e.clientY));
                    window.addEventListener('pointermove', e => { if (e.buttons) onTouch(e.clientX, e.clientY); });

                    function drawRibbon(baseY, amp, freq, phase, colorA, colorB) {
                      const grad = ctx.createLinearGradient(0, baseY - amp * 2, w, baseY + amp * 2);
                      grad.addColorStop(0, colorA);
                      grad.addColorStop(0.5, colorB);
                      grad.addColorStop(1, 'rgba(99,102,241,0)');

                      ctx.beginPath();
                      ctx.moveTo(0, h);
                      for (let x = 0; x <= w; x += 14) {
                        const nx = x / Math.max(w, 1);
                        const touchPull = pointer.energy * 36 * Math.exp(-Math.pow((nx - pointer.x) * 4, 2));
                        const y = baseY
                          + Math.sin(nx * freq + t + phase) * amp
                          + Math.cos(nx * (freq * 0.6) - t * 1.3 + phase) * (amp * 0.45)
                          - touchPull;
                        ctx.lineTo(x, y);
                      }
                      ctx.lineTo(w, h);
                      ctx.closePath();
                      ctx.fillStyle = grad;
                      ctx.fill();
                    }

                    function render() {
                      t += 0.018;
                      pointer.energy *= 0.96;

                      const bg = ctx.createLinearGradient(0, 0, 0, h);
                      bg.addColorStop(0, '#070B14');
                      bg.addColorStop(0.55, '#0D1528');
                      bg.addColorStop(1, '#050811');
                      ctx.fillStyle = bg;
                      ctx.fillRect(0, 0, w, h);

                      ctx.globalCompositeOperation = 'lighter';
                      drawRibbon(h * 0.38, 56, 3.2, 0.0, 'rgba(34,211,238,0.22)', 'rgba(99,102,241,0.14)');
                      drawRibbon(h * 0.48, 68, 2.6, 2.1, 'rgba(129,140,248,0.24)', 'rgba(16,185,129,0.12)');
                      drawRibbon(h * 0.58, 48, 3.8, 4.2, 'rgba(56,189,248,0.18)', 'rgba(168,85,247,0.18)');

                      for (const sp of sparks) {
                        sp.y -= sp.s;
                        if (sp.y < -0.05) { sp.y = 1.05; sp.x = Math.random(); }
                        const alpha = 0.25 + 0.55 * (0.5 + 0.5 * Math.sin(t * 2 + sp.p));
                        ctx.beginPath();
                        ctx.arc(sp.x * w, sp.y * h, sp.r, 0, Math.PI * 2);
                        ctx.fillStyle = 'rgba(165,243,252,' + alpha.toFixed(2) + ')';
                        ctx.fill();
                      }
                      ctx.globalCompositeOperation = 'source-over';
                      requestAnimationFrame(render);
                    }
                    render();
                """.trimIndent()
            )
        ),
        BuiltInTemplateSpec(
            id = "builtin_cyber_clock",
            title = "সাইবার রেডিয়াল ঘড়ি",
            sourceFileName = "cyber_radial_clock.zip",
            accentHex = "#818CF8",
            files = mapOf(
                "index.html" to """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
                      <link rel="stylesheet" href="clock.css" />
                    </head>
                    <body>
                      <canvas id="ringCanvas"></canvas>
                      <div class="hud">
                        <div class="time" id="timeText">00:00</div>
                        <div class="sec" id="secText">00 SEC</div>
                        <div class="date" id="dateText">ZIPPAPER LIVE</div>
                      </div>
                      <script src="clock.js"></script>
                    </body>
                    </html>
                """.trimIndent(),
                "clock.css" to """
                    * { margin: 0; padding: 0; box-sizing: border-box; }
                    html, body {
                      width: 100%; height: 100%; overflow: hidden;
                      background: #080B14;
                      font-family: system-ui, -apple-system, sans-serif;
                      color: #F1F5F9;
                    }
                    canvas { position: fixed; inset: 0; width: 100vw; height: 100vh; }
                    .hud {
                      position: fixed; inset: 0;
                      display: flex; flex-direction: column;
                      align-items: center; justify-content: center;
                      pointer-events: none;
                    }
                    .time {
                      font-size: 54px; font-weight: 700; letter-spacing: 3px;
                      text-shadow: 0 0 28px rgba(34,211,238,0.55);
                    }
                    .sec {
                      margin-top: 6px; font-size: 13px; letter-spacing: 4px;
                      color: #22D3EE; font-weight: 600;
                    }
                    .date {
                      margin-top: 12px; font-size: 12px; letter-spacing: 2px;
                      color: #94A3B8; text-transform: uppercase;
                    }
                """.trimIndent(),
                "clock.js" to """
                    const c = document.getElementById('ringCanvas');
                    const ctx = c.getContext('2d');
                    const timeEl = document.getElementById('timeText');
                    const secEl = document.getElementById('secText');
                    const dateEl = document.getElementById('dateText');

                    let w = 0, h = 0;
                    function resize() {
                      const dpr = Math.min(window.devicePixelRatio || 1, 2);
                      w = window.innerWidth; h = window.innerHeight;
                      c.width = Math.floor(w * dpr); c.height = Math.floor(h * dpr);
                      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
                    }
                    resize();
                    window.addEventListener('resize', resize);

                    function pad(n) { return String(n).padStart(2, '0'); }
                    const days = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT'];
                    const months = ['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'];

                    function draw() {
                      const now = new Date();
                      const hrs = now.getHours();
                      const mins = now.getMinutes();
                      const secs = now.getSeconds();
                      const ms = now.getMilliseconds();

                      timeEl.textContent = pad(hrs) + ':' + pad(mins);
                      secEl.textContent = pad(secs) + ' SEC';
                      dateEl.textContent = days[now.getDay()] + ' • ' + pad(now.getDate()) + ' ' + months[now.getMonth()];

                      ctx.fillStyle = '#080B14';
                      ctx.fillRect(0, 0, w, h);

                      // Subtle dot matrix grid
                      ctx.fillStyle = 'rgba(148,163,184,0.10)';
                      const step = 32;
                      for (let gx = (w % step) / 2; gx < w; gx += step) {
                        for (let gy = (h % step) / 2; gy < h; gy += step) {
                          ctx.fillRect(gx, gy, 1.5, 1.5);
                        }
                      }

                      const cx = w / 2, cy = h / 2;
                      const baseR = Math.min(w, h) * 0.34;
                      const start = -Math.PI / 2;

                      // Outer seconds track
                      ctx.lineWidth = 4;
                      ctx.strokeStyle = 'rgba(34,211,238,0.14)';
                      ctx.beginPath(); ctx.arc(cx, cy, baseR, 0, Math.PI * 2); ctx.stroke();

                      const secFrac = (secs + ms / 1000) / 60;
                      ctx.lineCap = 'round';
                      ctx.strokeStyle = '#22D3EE';
                      ctx.beginPath(); ctx.arc(cx, cy, baseR, start, start + secFrac * Math.PI * 2); ctx.stroke();

                      // Inner minutes ring
                      const minR = baseR - 18;
                      ctx.lineWidth = 3;
                      ctx.strokeStyle = 'rgba(129,140,248,0.16)';
                      ctx.beginPath(); ctx.arc(cx, cy, minR, 0, Math.PI * 2); ctx.stroke();

                      const minFrac = (mins + secs / 60) / 60;
                      ctx.strokeStyle = '#818CF8';
                      ctx.beginPath(); ctx.arc(cx, cy, minR, start, start + minFrac * Math.PI * 2); ctx.stroke();

                      // Orbiting spark
                      const angle = start + secFrac * Math.PI * 2;
                      const px = cx + Math.cos(angle) * baseR;
                      const py = cy + Math.sin(angle) * baseR;
                      ctx.fillStyle = '#FBBF24';
                      ctx.beginPath(); ctx.arc(px, py, 5, 0, Math.PI * 2); ctx.fill();

                      requestAnimationFrame(draw);
                    }
                    draw();
                """.trimIndent()
            )
        ),
        BuiltInTemplateSpec(
            id = "builtin_cosmic_web",
            title = "কসমিক নক্ষত্র জাল",
            sourceFileName = "cosmic_constellation.zip",
            accentHex = "#FBBF24",
            files = mapOf(
                "index.html" to """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
                      <style>
                        * { margin: 0; padding: 0; box-sizing: border-box; }
                        html, body { width: 100%; height: 100%; overflow: hidden; background: #060913; }
                        canvas { display: block; width: 100vw; height: 100vh; }
                      </style>
                    </head>
                    <body>
                      <canvas id="cosmos"></canvas>
                      <script>
                        const canvas = document.getElementById('cosmos');
                        const ctx = canvas.getContext('2d');
                        let w = 0, h = 0;
                        function resize() {
                          const dpr = Math.min(window.devicePixelRatio || 1, 2);
                          w = window.innerWidth; h = window.innerHeight;
                          canvas.width = Math.floor(w * dpr); canvas.height = Math.floor(h * dpr);
                          ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
                        }
                        resize();
                        window.addEventListener('resize', resize);

                        const nodes = Array.from({ length: 48 }, () => ({
                          x: Math.random() * 1000,
                          y: Math.random() * 1800,
                          vx: (Math.random() - 0.5) * 0.45,
                          vy: (Math.random() - 0.5) * 0.45,
                          r: 1.5 + Math.random() * 2.2,
                          amber: Math.random() > 0.72
                        }));

                        let pulse = null;
                        window.addEventListener('pointerdown', e => {
                          pulse = { x: e.clientX, y: e.clientY, r: 6, a: 0.9 };
                        });

                        function tick() {
                          const grad = ctx.createRadialGradient(w * 0.5, h * 0.35, 20, w * 0.5, h * 0.5, Math.max(w, h) * 0.85);
                          grad.addColorStop(0, '#131C38');
                          grad.addColorStop(0.55, '#090E1D');
                          grad.addColorStop(1, '#04060D');
                          ctx.fillStyle = grad;
                          ctx.fillRect(0, 0, w, h);

                          for (const n of nodes) {
                            n.x += n.vx; n.y += n.vy;
                            if (n.x < 0) n.x = w; if (n.x > w) n.x = 0;
                            if (n.y < 0) n.y = h; if (n.y > h) n.y = 0;
                          }

                          const maxDist = Math.min(w, h) * 0.28;
                          for (let i = 0; i < nodes.length; i++) {
                            for (let j = i + 1; j < nodes.length; j++) {
                              const dx = nodes[i].x - nodes[j].x;
                              const dy = nodes[i].y - nodes[j].y;
                              const d = Math.hypot(dx, dy);
                              if (d < maxDist) {
                                const alpha = (1 - d / maxDist) * 0.32;
                                ctx.strokeStyle = 'rgba(129,140,248,' + alpha.toFixed(2) + ')';
                                ctx.lineWidth = 1;
                                ctx.beginPath();
                                ctx.moveTo(nodes[i].x, nodes[i].y);
                                ctx.lineTo(nodes[j].x, nodes[j].y);
                                ctx.stroke();
                              }
                            }
                          }

                          for (const n of nodes) {
                            ctx.fillStyle = n.amber ? '#FBBF24' : '#38BDF8';
                            ctx.beginPath();
                            ctx.arc(n.x, n.y, n.r, 0, Math.PI * 2);
                            ctx.fill();
                          }

                          if (pulse) {
                            ctx.strokeStyle = 'rgba(251,191,36,' + pulse.a.toFixed(2) + ')';
                            ctx.lineWidth = 2;
                            ctx.beginPath();
                            ctx.arc(pulse.x, pulse.y, pulse.r, 0, Math.PI * 2);
                            ctx.stroke();
                            pulse.r += 4.5;
                            pulse.a *= 0.94;
                            if (pulse.a < 0.03) pulse = null;
                          }

                          requestAnimationFrame(tick);
                        }
                        tick();
                      </script>
                    </body>
                    </html>
                """.trimIndent()
            )
        )
    )

    fun createBlankStarterHtml(title: String): String {
        val safeTitle = title
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return """
            <!DOCTYPE html>
            <html lang="bn">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
              <style>
                * { margin: 0; padding: 0; box-sizing: border-box; }
                html, body {
                  width: 100%; height: 100%; overflow: hidden;
                  background: linear-gradient(145deg, #090D18 0%, #14223B 50%, #0A1020 100%);
                  display: flex; align-items: center; justify-content: center;
                  font-family: system-ui, sans-serif; color: #E2E8F0;
                }
                .orb {
                  width: 220px; height: 220px; border-radius: 50%;
                  background: radial-gradient(circle at 35% 35%, #22D3EE, #6366F1 65%, transparent 72%);
                  filter: blur(2px);
                  animation: float 5s ease-in-out infinite;
                  display: flex; align-items: center; justify-content: center;
                  text-align: center; padding: 24px;
                  box-shadow: 0 0 60px rgba(34,211,238,0.35);
                }
                .label { font-size: 20px; font-weight: 700; letter-spacing: 0.5px; }
                @keyframes float {
                  0%, 100% { transform: translateY(-14px) scale(1); }
                  50% { transform: translateY(14px) scale(1.06); }
                }
              </style>
            </head>
            <body>
              <div class="orb">
                <div class="label">$safeTitle</div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }
}

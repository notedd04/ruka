package com.example.engine

/**
 * Finished, tested starter creations for the non-game kinds. Each is one offline HTML file that
 * follows the AIO quality bar (safe areas, 44px targets, light/dark, reduced motion, no network).
 * Generated from `tpl/` HTML files; edit the HTML sources and regenerate rather than hand-editing.
 */
object CreationTemplates {
    /** Returns a ready-to-run starter for [category], or null when the kind has no dedicated template. */
    fun htmlFor(category: ArkCategory, title: String): String? {
        val raw = when (category) {
            ArkCategory.DOCUMENT -> DOCUMENT_HTML
            ArkCategory.PRESENTATION -> PRESENTATION_HTML
            ArkCategory.WEBSITE -> WEBSITE_HTML
            ArkCategory.DATA_VISUAL, ArkCategory.UTILITY_DASHBOARD -> DASHBOARD_HTML
            ArkCategory.DIAGRAM -> DIAGRAM_HTML
            ArkCategory.QUIZ_FORM -> QUIZ_HTML
            ArkCategory.SIMULATION -> SIMULATION_HTML
            ArkCategory.MUSIC_PLAYER -> MUSIC_PLAYER_HTML
            else -> return null
        }
        return raw.replace("__TITLE__", escapeHtml(title))
    }

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val DOCUMENT_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
body{background:var(--surface2)}
.bar{position:sticky;top:0;z-index:5;display:flex;gap:8px;align-items:center;padding:8px 12px;background:color-mix(in srgb,var(--bg) 88%,transparent);backdrop-filter:blur(14px);border-bottom:1px solid var(--line);overflow-x:auto}
.bar b{font-family:var(--disp);margin-right:auto;white-space:nowrap}.bar button{white-space:nowrap;flex:none}
.bar button[aria-pressed=true]{background:var(--cobalt);color:#fff;border-color:transparent}
.desk{padding:20px 12px 48px;display:flex;justify-content:center}
.page{width:100%;max-width:794px;background:#fff;color:#141824;border-radius:6px;padding:clamp(22px,6vw,64px);box-shadow:0 24px 60px rgba(0,0,0,.35);font-family:Georgia,"Times New Roman",serif;font-size:var(--fs,16px);line-height:1.65}
.page[contenteditable=true]{outline:2px dashed var(--cobalt);outline-offset:6px}
.page h1{font-family:var(--disp);font-size:2.1em;color:#0B1020;margin-bottom:.15em}
.page h2{font-family:var(--disp);font-size:1.2em;color:#2F5BFF;margin:1.7em 0 .5em;padding-bottom:.25em;border-bottom:2px solid #E4EAFB}
.page .sub{color:#55648A;margin:0 0 1.2em}
.meta{display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:10px;margin:1.2em 0;font-family:var(--font);font-size:.82em}
.meta div{background:#F1F5FF;border-radius:8px;padding:10px 12px}.meta span{display:block;color:#55648A;font-size:.85em}
.page table{width:100%;border-collapse:collapse;font-family:var(--font);font-size:.88em}
.page th,.page td{text-align:left;padding:9px 10px;border-bottom:1px solid #E4EAFB}.page th{color:#55648A;font-weight:600}
.page li{margin:.3em 0}.callout{border-left:4px solid #2F5BFF;background:#F1F5FF;padding:12px 16px;border-radius:0 8px 8px 0;font-family:var(--font);font-size:.92em}
.toast{position:fixed;left:50%;bottom:calc(20px + env(safe-area-inset-bottom));transform:translate(-50%,20px);background:var(--text);color:var(--bg);padding:10px 18px;border-radius:999px;opacity:0;transition:.3s;pointer-events:none}.toast.on{opacity:1;transform:translate(-50%,0)}
@media print{.bar,.toast{display:none}body,.desk{background:#fff;padding:0}.page{box-shadow:none;max-width:none;padding:0}}
</style></head><body>
<div class="bar" role="toolbar" aria-label="Document tools"><b>__TITLE__</b>
<button id="edit" aria-pressed="false">Edit</button><button id="dec" aria-label="Smaller text">A−</button><button id="inc" aria-label="Larger text">A+</button><button id="copy">Copy text</button><button id="print" class="primary">Print / PDF</button></div>
<main class="desk"><article class="page" id="doc">
<h1>__TITLE__</h1><p class="sub">Project brief · prepared for review</p>
<div class="meta"><div><span>Owner</span>Your name</div><div><span>Status</span>Draft v1</div><div><span>Target date</span>End of quarter</div><div><span>Audience</span>Core team</div></div>
<h2>Summary</h2><p>This document defines what we are building, why it matters, and how we will know it worked. It is intentionally short: every section can be edited in place, and the whole page prints cleanly to PDF.</p>
<div class="callout"><b>Decision needed:</b> approve the scope below so work can begin next week.</div>
<h2>Goals</h2><ul><li>Deliver a first usable version within the first milestone.</li><li>Keep scope small enough to review in one sitting.</li><li>Measure success with two or three numbers, not a long list.</li></ul>
<h2>Plan</h2><table><thead><tr><th>Phase</th><th>Outcome</th><th>Timing</th></tr></thead><tbody><tr><td>Discover</td><td>Requirements agreed</td><td>Week 1</td></tr><tr><td>Build</td><td>Working first version</td><td>Weeks 2–4</td></tr><tr><td>Review</td><td>Feedback folded in</td><td>Week 5</td></tr><tr><td>Launch</td><td>Shared with everyone</td><td>Week 6</td></tr></tbody></table>
<h2>Risks</h2><ul><li><b>Scope creep</b> — mitigate by freezing the goal list after review.</li><li><b>Unclear ownership</b> — name one owner per phase.</li></ul>
<h2>Next steps</h2><ol><li>Review this draft and leave edits directly on the page.</li><li>Confirm owner and target date.</li><li>Kick off the Discover phase.</li></ol>
</article></main><div class="toast" id="toast" role="status"></div>
<script>
(function(){var doc=document.getElementById('doc'),edit=document.getElementById('edit'),toast=document.getElementById('toast'),fs=16,KEY='aio_doc_'+document.title;
function say(t){toast.textContent=t;toast.classList.add('on');setTimeout(function(){toast.classList.remove('on')},1600)}
try{var s=localStorage.getItem(KEY);if(s){doc.innerHTML=s}}catch(e){}
function save(){try{localStorage.setItem(KEY,doc.innerHTML)}catch(e){}}
edit.onclick=function(){var on=doc.getAttribute('contenteditable')!=='true';doc.setAttribute('contenteditable',on);edit.setAttribute('aria-pressed',on);edit.textContent=on?'Done':'Edit';if(!on){save();say('Saved on this device')}};
doc.addEventListener('input',save);
function size(d){fs=Math.max(12,Math.min(24,fs+d));doc.style.setProperty('--fs',fs+'px')}
document.getElementById('dec').onclick=function(){size(-1)};document.getElementById('inc').onclick=function(){size(1)};
document.getElementById('copy').onclick=function(){var t=doc.innerText;try{navigator.clipboard.writeText(t).then(function(){say('Copied')},function(){say('Copy not available')})}catch(e){say('Copy not available')}};
document.getElementById('print').onclick=function(){try{window.print()}catch(e){say('Printing not available here')}};
})();
</script></body></html>
"""

    private val PRESENTATION_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
html,body{height:100%;overflow:hidden;touch-action:pan-y;user-select:none;-webkit-user-select:none}
.deck{position:fixed;inset:0;background:radial-gradient(120% 90% at 20% 0%,#16254f 0%,var(--bg) 60%)}
@media (prefers-color-scheme:light){.deck{background:radial-gradient(120% 90% at 20% 0%,#DDE6FF 0%,var(--bg) 60%)}}
.slide{position:absolute;inset:0;display:flex;flex-direction:column;justify-content:center;padding:calc(7vmin + env(safe-area-inset-top)) 8vmin calc(9vmin + env(safe-area-inset-bottom));opacity:0;transform:translateX(6%) scale(.98);transition:opacity .45s ease,transform .6s cubic-bezier(.2,.8,.2,1);pointer-events:none}
.slide.past{transform:translateX(-6%) scale(.98)}.slide.on{opacity:1;transform:none;pointer-events:auto}
.kick{font:600 clamp(11px,2.2vmin,15px)/1 var(--font);letter-spacing:.18em;text-transform:uppercase;color:var(--ice);margin-bottom:2.5vmin}
.slide h1{font-size:clamp(34px,10vmin,88px)}.slide h2{font-size:clamp(26px,6.4vmin,56px);margin-bottom:3vmin}
.slide p,.slide li{font-size:clamp(16px,3vmin,26px);color:var(--muted);max-width:34ch}.slide ul{padding-left:1.1em;margin:0}.slide li{margin:1.2vmin 0;color:var(--text)}
.grad{background:linear-gradient(100deg,var(--cobalt),var(--ice));-webkit-background-clip:text;background-clip:text;color:transparent}
.stats{display:grid;grid-template-columns:repeat(auto-fit,minmax(120px,1fr));gap:3vmin;margin-top:2vmin}.stat b{display:block;font:700 clamp(32px,9vmin,76px)/1 var(--disp)}.stat span{color:var(--muted);font-size:clamp(12px,2.4vmin,18px)}
.bars{display:flex;align-items:flex-end;gap:2vmin;height:28vmin;margin-top:3vmin}.bars i{flex:1;background:linear-gradient(var(--ice),var(--cobalt));border-radius:8px 8px 0 0;height:0;transition:height .9s cubic-bezier(.2,.8,.2,1) .25s}
.slide.on .bars i{height:var(--h)}
.steps{display:grid;gap:2vmin;margin-top:2vmin}.step{display:flex;gap:2.4vmin;align-items:center;font-size:clamp(15px,3vmin,24px)}.step em{font:700 1em var(--disp);font-style:normal;width:2.2em;height:2.2em;border-radius:50%;background:var(--cobalt);color:#fff;display:grid;place-items:center;flex:none}
.hud{position:fixed;left:0;right:0;bottom:0;padding:0 4vmin calc(2.5vmin + env(safe-area-inset-bottom));display:flex;align-items:center;gap:12px;font-size:13px;color:var(--muted);z-index:4}
.prog{flex:1;height:3px;background:var(--line);border-radius:3px;overflow:hidden}.prog i{display:block;height:100%;width:0;background:linear-gradient(90deg,var(--cobalt),var(--ice));transition:width .4s}
.hud button{min-height:36px;min-width:36px;padding:0 10px;font-size:13px}
.deck.grid{overflow:auto;display:grid;grid-template-columns:repeat(auto-fill,minmax(180px,1fr));gap:12px;padding:16px;align-content:start}
.deck.grid .slide{position:relative;inset:auto;opacity:1;transform:none;pointer-events:auto;aspect-ratio:16/10;padding:14px;border:1px solid var(--line);border-radius:12px;background:var(--surface);overflow:hidden;cursor:pointer}
.deck.grid .slide *{font-size:9px!important;margin:0!important;max-width:none!important}.deck.grid .slide.on{border-color:var(--ice)}
</style></head><body>
<main class="deck" id="deck" aria-label="Presentation">
<section class="slide"><div class="kick">Presentation</div><h1><span class="grad">__TITLE__</span></h1><p style="margin-top:3vmin">One clear idea, told in six slides. Swipe or tap the edges to move.</p></section>
<section class="slide"><div class="kick">The problem</div><h2>People lose hours to work that should take minutes.</h2><ul><li>Tools don’t talk to each other</li><li>Context gets lost between steps</li><li>Good ideas stall before they ship</li></ul></section>
<section class="slide"><div class="kick">The idea</div><h2>One place to go from thought to finished.</h2><p>Describe what you want, see it take shape, refine it with a tap. No setup, no waiting.</p></section>
<section class="slide"><div class="kick">Momentum</div><h2>Growth that compounds.</h2><div class="bars" aria-hidden="true"><i style="--h:22%"></i><i style="--h:34%"></i><i style="--h:41%"></i><i style="--h:58%"></i><i style="--h:76%"></i><i style="--h:100%"></i></div><div class="stats"><div class="stat"><b class="grad">4.5×</b><span>faster to first result</span></div><div class="stat"><b class="grad">92%</b><span>finish what they start</span></div></div></section>
<section class="slide"><div class="kick">Roadmap</div><h2>Three steps to launch.</h2><div class="steps"><div class="step"><em>1</em>Prototype with real users</div><div class="step"><em>2</em>Polish the core loop</div><div class="step"><em>3</em>Open to everyone</div></div></section>
<section class="slide"><div class="kick">Next</div><h1>Let’s <span class="grad">build it.</span></h1><p style="margin-top:3vmin">Questions, feedback, and ideas welcome.</p></section>
</main>
<div class="hud"><span id="cnt">1 / 6</span><div class="prog"><i id="bar"></i></div><button id="ov" aria-label="Overview">Grid</button><button id="fs" aria-label="Fullscreen">Full</button></div>
<script>
(function(){var deck=document.getElementById('deck'),slides=[].slice.call(deck.querySelectorAll('.slide')),bar=document.getElementById('bar'),cnt=document.getElementById('cnt'),i=0;
function go(n){i=Math.max(0,Math.min(slides.length-1,n));slides.forEach(function(s,k){s.classList.toggle('on',k===i);s.classList.toggle('past',k<i);s.setAttribute('aria-hidden',String(k!==i))});bar.style.width=((i+1)/slides.length*100)+'%';cnt.textContent=(i+1)+' / '+slides.length}
function grid(on){deck.classList.toggle('grid',on===undefined?!deck.classList.contains('grid'):on);if(!deck.classList.contains('grid'))go(i)}
var sx=0,sy=0,t0=0;deck.addEventListener('pointerdown',function(e){sx=e.clientX;sy=e.clientY;t0=Date.now()});
deck.addEventListener('pointerup',function(e){if(deck.classList.contains('grid'))return;var dx=e.clientX-sx,dy=e.clientY-sy;if(Math.abs(dx)>50&&Math.abs(dx)>Math.abs(dy)){go(i+(dx<0?1:-1))}else if(Math.abs(dx)<10&&Math.abs(dy)<10&&Date.now()-t0<350){var w=window.innerWidth;if(e.clientX>w*.66)go(i+1);else if(e.clientX<w*.33)go(i-1)}});
slides.forEach(function(s,k){s.addEventListener('click',function(){if(deck.classList.contains('grid')){i=k;grid(false)}})});
document.addEventListener('keydown',function(e){var k=e.key;if(k==='ArrowRight'||k==='PageDown'||k===' ')go(i+1);else if(k==='ArrowLeft'||k==='PageUp')go(i-1);else if(k==='Home')go(0);else if(k==='End')go(slides.length-1);else if(k==='o'||k==='O')grid();else if(k==='Escape')grid(false)});
document.getElementById('ov').onclick=function(){grid()};
document.getElementById('fs').onclick=function(){try{if(document.fullscreenElement){document.exitFullscreen()}else{document.documentElement.requestFullscreen()}}catch(e){}};
go(0)})();
</script></body></html>
"""

    private val WEBSITE_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
html{scroll-behavior:smooth}
.wrap{max-width:1040px;margin:0 auto;padding:0 20px}
nav{position:sticky;top:0;z-index:10;backdrop-filter:blur(14px);background:color-mix(in srgb,var(--bg) 80%,transparent);border-bottom:1px solid var(--line)}
nav .wrap{display:flex;align-items:center;gap:16px;min-height:60px}nav b{font-family:var(--disp);font-size:1.15rem;margin-right:auto}
nav a{color:var(--muted);text-decoration:none;padding:10px 6px;font-size:.95rem}nav a:hover{color:var(--text)}
@media(max-width:560px){nav a.hide{display:none}}
.hero{position:relative;overflow:hidden;padding:clamp(56px,14vw,140px) 0 clamp(48px,10vw,110px);text-align:center}
.hero::before,.hero::after{content:"";position:absolute;width:60vmax;height:60vmax;border-radius:50%;filter:blur(90px);opacity:.35;z-index:-1;animation:drift 18s ease-in-out infinite alternate}
.hero::before{background:var(--cobalt);left:-20vmax;top:-30vmax}.hero::after{background:var(--ice);right:-25vmax;top:-10vmax;animation-delay:-9s}
@keyframes drift{to{transform:translate(8vmax,6vmax) scale(1.1)}}
.hero h1{font-size:clamp(2.2rem,8vw,4.6rem);max-width:15ch;margin:0 auto 18px}.hero p{color:var(--muted);font-size:clamp(1rem,2.6vw,1.25rem);max-width:46ch;margin:0 auto 28px}
.cta{display:inline-flex;gap:10px;flex-wrap:wrap;justify-content:center}.cta a{display:inline-flex;align-items:center;min-height:48px;padding:0 24px;border-radius:14px;text-decoration:none;font-weight:600;border:1px solid var(--line);color:var(--text)}.cta a.primary{background:var(--cobalt);color:#fff;border-color:transparent}
section{padding:clamp(40px,8vw,84px) 0}section h2{font-size:clamp(1.6rem,5vw,2.4rem);margin-bottom:10px}.lead{color:var(--muted);margin:0 0 28px;max-width:52ch}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px}
.card{background:var(--surface);border:1px solid var(--line);border-radius:18px;padding:22px}.card h3{font-size:1.1rem;margin:10px 0 6px}.card p{margin:0;color:var(--muted);font-size:.95rem}
.ico{width:42px;height:42px;border-radius:12px;display:grid;place-items:center;background:linear-gradient(135deg,var(--cobalt),var(--ice));color:#fff;font-weight:700}
.price{font:700 2.4rem var(--disp)}.price small{font:400 .9rem var(--font);color:var(--muted)}.card.pop{border-color:var(--cobalt);box-shadow:0 0 0 1px var(--cobalt),0 18px 50px color-mix(in srgb,var(--cobalt) 25%,transparent)}
.card ul{list-style:none;padding:0;margin:14px 0 0;color:var(--muted);font-size:.92rem}.card li{padding:5px 0 5px 16px;position:relative}.card li::before{content:"";position:absolute;left:0;top:11px;width:6px;height:6px;border-radius:50%;background:var(--ok)}
details{border-bottom:1px solid var(--line);padding:14px 0}summary{cursor:pointer;font-weight:600;min-height:44px;display:flex;align-items:center}details p{color:var(--muted);margin:6px 0 0}
form{display:grid;gap:12px;max-width:460px}label{font-size:.9rem;color:var(--muted)}input,textarea{width:100%;min-height:48px;padding:12px 14px;border-radius:12px;border:1px solid var(--line);background:var(--surface);color:var(--text);font:inherit;margin-top:6px}
input[aria-invalid=true],textarea[aria-invalid=true]{border-color:var(--bad)}.err{color:var(--bad);font-size:.82rem;min-height:1em}
footer{border-top:1px solid var(--line);padding:30px 0;color:var(--muted);font-size:.9rem;text-align:center}
.rv{opacity:0;transform:translateY(18px);transition:opacity .7s ease,transform .7s cubic-bezier(.2,.8,.2,1)}.rv.in{opacity:1;transform:none}
.toast{position:fixed;left:50%;bottom:calc(20px + env(safe-area-inset-bottom));transform:translate(-50%,20px);background:var(--text);color:var(--bg);padding:12px 20px;border-radius:999px;opacity:0;transition:.3s;pointer-events:none;z-index:20}.toast.on{opacity:1;transform:translate(-50%,0)}
</style></head><body>
<nav><div class="wrap"><b>__TITLE__</b><a class="hide" href="#features">Features</a><a class="hide" href="#pricing">Pricing</a><a href="#contact">Contact</a></div></nav>
<header class="hero"><div class="wrap"><h1>Make something people <span style="background:linear-gradient(100deg,var(--cobalt),var(--ice));-webkit-background-clip:text;background-clip:text;color:transparent">love to use.</span></h1><p>A fast, focused way to go from idea to launch. No clutter, no learning curve.</p><div class="cta"><a class="primary" href="#contact">Get started</a><a href="#features">See how it works</a></div></div></header>
<section id="features"><div class="wrap"><h2 class="rv">Everything you need, nothing you don’t.</h2><p class="lead rv">Three things done exceptionally well.</p>
<div class="grid"><div class="card rv"><div class="ico">1</div><h3>Instant start</h3><p>Open it and begin. Your work is saved on your device automatically.</p></div><div class="card rv"><div class="ico">2</div><h3>Made for touch</h3><p>Large targets, smooth motion and layouts that fit any screen from 320px up.</p></div><div class="card rv"><div class="ico">3</div><h3>Private by default</h3><p>Nothing leaves your device unless you choose to share it.</p></div></div></div></section>
<section id="pricing"><div class="wrap"><h2 class="rv">Simple pricing.</h2><p class="lead rv">Start free. Upgrade when you outgrow it.</p>
<div class="grid"><div class="card rv"><h3>Free</h3><div class="price">${'$'}0<small> /month</small></div><ul><li>Core features</li><li>One project</li></ul></div><div class="card pop rv"><h3>Pro</h3><div class="price">${'$'}9<small> /month</small></div><ul><li>Everything in Free</li><li>Unlimited projects</li><li>Priority support</li></ul></div></div></div></section>
<section><div class="wrap"><h2 class="rv">Questions</h2><div class="rv"><details><summary>Do I need an account?</summary><p>No. Everything works without signing in.</p></details><details><summary>Does it work offline?</summary><p>Yes, after the first load it works without a connection.</p></details><details><summary>Can I cancel anytime?</summary><p>Yes. There are no contracts or hidden fees.</p></details></div></div></section>
<section id="contact"><div class="wrap"><h2 class="rv">Say hello.</h2><p class="lead rv">We reply within a day.</p>
<form id="f" novalidate class="rv"><div><label for="n">Name</label><input id="n" autocomplete="name" required><div class="err" id="en"></div></div><div><label for="e">Email</label><input id="e" type="email" autocomplete="email" required><div class="err" id="ee"></div></div><div><label for="m">Message</label><textarea id="m" rows="4" required></textarea><div class="err" id="em"></div></div><button class="primary" type="submit">Send message</button></form></div></section>
<footer><div class="wrap">© <span id="y"></span> __TITLE__ · Made with AIO</div></footer>
<div class="toast" id="toast" role="status"></div>
<script>
(function(){document.getElementById('y').textContent=new Date().getFullYear();
var io=null;try{io=new IntersectionObserver(function(es){es.forEach(function(e){if(e.isIntersecting){e.target.classList.add('in');io.unobserve(e.target)}})},{threshold:.12})}catch(e){}
[].forEach.call(document.querySelectorAll('.rv'),function(el){if(io)io.observe(el);else el.classList.add('in')});
var f=document.getElementById('f'),toast=document.getElementById('toast');
function bad(id,eid,msg){var el=document.getElementById(id);el.setAttribute('aria-invalid',msg?'true':'false');document.getElementById(eid).textContent=msg||'';return !msg}
f.addEventListener('submit',function(ev){ev.preventDefault();var n=f.n.value.trim(),e=f.e.value.trim(),m=f.m.value.trim();
var ok=bad('n','en',n?'':'Please enter your name.');ok=bad('e','ee',/^[^@\s]+@[^@\s]+\.[^@\s]+${'$'}/.test(e)?'':'Enter a valid email address.')&&ok;ok=bad('m','em',m.length>=10?'':'Tell us a little more (10+ characters).')&&ok;
if(!ok)return;f.reset();toast.textContent='Thanks '+n.split(' ')[0]+', message sent.';toast.classList.add('on');setTimeout(function(){toast.classList.remove('on')},2600)});
})();
</script></body></html>
"""

    private val DASHBOARD_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
.top{position:sticky;top:0;z-index:5;display:flex;align-items:center;gap:10px;padding:12px 16px;background:color-mix(in srgb,var(--bg) 88%,transparent);backdrop-filter:blur(14px);border-bottom:1px solid var(--line)}
.top h1{font-size:1.15rem;margin-right:auto}.seg{display:flex;background:var(--surface);border:1px solid var(--line);border-radius:12px;padding:3px}.seg button{border:0;background:none;min-height:38px;border-radius:9px;padding:0 14px;color:var(--muted)}.seg button[aria-pressed=true]{background:var(--cobalt);color:#fff}
main{padding:16px;max-width:1100px;margin:0 auto;display:grid;gap:14px}.kpis{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:12px}
.panel{background:var(--surface);border:1px solid var(--line);border-radius:18px;padding:16px}.panel h2{font-size:.95rem;color:var(--muted);font-weight:600;margin-bottom:10px;font-family:var(--font);letter-spacing:0}
.kpi b{display:block;font:700 1.8rem var(--disp);font-variant-numeric:tabular-nums}.kpi span{font-size:.82rem}.up{color:var(--ok)}.down{color:var(--bad)}
.row{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:14px}svg{width:100%;height:auto;display:block;touch-action:none}
.tip{position:absolute;pointer-events:none;background:var(--text);color:var(--bg);padding:6px 10px;border-radius:8px;font-size:.8rem;opacity:0;transition:opacity .15s;white-space:nowrap;transform:translate(-50%,-120%)}
.rel{position:relative}.legend{display:flex;gap:14px;flex-wrap:wrap;font-size:.82rem;color:var(--muted);margin-top:8px}.legend i{display:inline-block;width:10px;height:10px;border-radius:3px;margin-right:6px}
.take{font:600 1.05rem var(--disp);padding:4px 2px}
</style></head><body>
<div class="top"><h1>__TITLE__</h1><div class="seg" id="seg" role="group" aria-label="Range"><button data-r="7" aria-pressed="false">7d</button><button data-r="30" aria-pressed="true">30d</button><button data-r="90" aria-pressed="false">90d</button></div></div>
<main><div class="take" id="take"></div><div class="kpis" id="kpis"></div>
<div class="row"><div class="panel rel"><h2>Revenue</h2><div id="line"></div><div class="tip" id="tip"></div></div><div class="panel"><h2>Orders by channel</h2><div id="bars"></div></div></div>
<div class="row"><div class="panel"><h2>Traffic mix</h2><div id="donut"></div><div class="legend" id="leg"></div></div></div></main>
<script>
(function(){
/* DATA: replace this object with real numbers; everything below re-renders from it. */
var DATA={channels:[{n:'Direct',c:'#3D6BFF',w:.38},{n:'Search',c:'#9FE8FF',w:.27},{n:'Social',c:'#A78BFA',w:.21},{n:'Email',c:'#4ADE80',w:.14}],seed:7};
var range=30;function rng(s){return function(){s=(s*1664525+1013904223)%4294967296;return s/4294967296}}
function series(n){var r=rng(DATA.seed),v=[],x=1200;for(var i=0;i<n;i++){x+=(r()-.42)*160+i*1.2;v.push(Math.max(200,Math.round(x)))}return v}
function fmt(n){return n>=1000?(n/1000).toFixed(1)+'k':String(Math.round(n))}function money(n){return '${'$'}'+fmt(n)}
var NS='http://www.w3.org/2000/svg';
function lineChart(v){var W=640,H=260,P=28,mx=Math.max.apply(null,v),mn=Math.min.apply(null,v),sx=(W-P*2)/(v.length-1),sy=function(y){return H-P-(y-mn)/(mx-mn||1)*(H-P*2)};
var d='',a='';v.forEach(function(y,i){var X=P+i*sx,Y=sy(y);d+=(i?'L':'M')+X.toFixed(1)+' '+Y.toFixed(1);});a=d+'L'+(W-P)+' '+(H-P)+'L'+P+' '+(H-P)+'Z';
var g='';for(var k=0;k<4;k++){var gy=P+k*(H-P*2)/3;g+='<line x1="'+P+'" x2="'+(W-P)+'" y1="'+gy+'" y2="'+gy+'" stroke="var(--line)" stroke-dasharray="3 5"/>'}
return '<svg viewBox="0 0 '+W+' '+H+'" role="img" aria-label="Revenue over time"><defs><linearGradient id="lg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3D6BFF" stop-opacity=".45"/><stop offset="1" stop-color="#3D6BFF" stop-opacity="0"/></linearGradient></defs>'+g+'<path d="'+a+'" fill="url(#lg)"/><path id="lp" d="'+d+'" fill="none" stroke="#3D6BFF" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/><circle id="dot" r="6" fill="#9FE8FF" stroke="var(--bg)" stroke-width="3" cx="-20" cy="-20"/><rect id="hit" x="0" y="0" width="'+W+'" height="'+H+'" fill="transparent"/></svg>'}
function barChart(vals){var W=320,H=220,m=Math.max.apply(null,vals.map(function(b){return b.v})),bw=44,gap=(W-bw*vals.length)/(vals.length+1),s='<svg viewBox="0 0 '+W+' '+H+'" role="img" aria-label="Orders by channel">';
vals.forEach(function(b,i){var h=(b.v/m)*(H-50),x=gap+i*(bw+gap),y=H-30-h;s+='<rect x="'+x+'" y="'+y+'" width="'+bw+'" height="'+h+'" rx="8" fill="'+b.c+'"><animate attributeName="height" from="0" to="'+h+'" dur=".7s" fill="freeze"/><animate attributeName="y" from="'+(H-30)+'" to="'+y+'" dur=".7s" fill="freeze"/></rect><text x="'+(x+bw/2)+'" y="'+(y-6)+'" text-anchor="middle" font-size="12" fill="var(--text)">'+b.v+'</text><text x="'+(x+bw/2)+'" y="'+(H-10)+'" text-anchor="middle" font-size="11" fill="var(--muted)">'+b.n+'</text>'});return s+'</svg>'}
function donut(){var R=70,C=2*Math.PI*R,off=0,s='<svg viewBox="0 0 200 200" role="img" aria-label="Traffic mix"><g transform="rotate(-90 100 100)">';
DATA.channels.forEach(function(c){var l=c.w*C;s+='<circle cx="100" cy="100" r="'+R+'" fill="none" stroke="'+c.c+'" stroke-width="26" stroke-dasharray="'+l+' '+(C-l)+'" stroke-dashoffset="'+(-off)+'"/>';off+=l});return s+'</g><text x="100" y="106" text-anchor="middle" font-size="22" font-family="var(--disp)" fill="var(--text)" font-weight="700">'+DATA.channels.length+' sources</text></svg>'}
function count(el,to,f){var t0=null,dur=700;function step(t){if(t0===null)t0=t;var p=Math.min(1,(t-t0)/dur),e=1-Math.pow(1-p,3);el.textContent=f(to*e);if(p<1)requestAnimationFrame(step)}requestAnimationFrame(step)}
function render(){var v=series(range),tot=v.reduce(function(a,b){return a+b},0),first=v[0],last=v[v.length-1],ch=(last-first)/first*100;
document.getElementById('take').textContent='Revenue is '+(ch>=0?'up ':'down ')+Math.abs(ch).toFixed(1)+'% over the last '+range+' days.';
var k=[{l:'Revenue',v:tot,f:money,d:ch},{l:'Orders',v:Math.round(tot/48),f:fmt,d:ch*.6},{l:'Avg. order',v:48.6,f:function(n){return '${'$'}'+n.toFixed(2)},d:1.8},{l:'Conversion',v:3.4,f:function(n){return n.toFixed(1)+'%'},d:-.4}];
var h='';k.forEach(function(x,i){h+='<div class="panel kpi"><span>'+x.l+'</span><b id="k'+i+'">0</b><span class="'+(x.d>=0?'up':'down')+'">'+(x.d>=0?'+':'-')+Math.abs(x.d).toFixed(1)+'%</span></div>'});document.getElementById('kpis').innerHTML=h;k.forEach(function(x,i){count(document.getElementById('k'+i),x.v,x.f)});
document.getElementById('line').innerHTML=lineChart(v);var lp=document.getElementById('lp'),L=lp.getTotalLength?lp.getTotalLength():0;if(L){lp.style.strokeDasharray=L;lp.style.strokeDashoffset=L;lp.getBoundingClientRect();lp.style.transition='stroke-dashoffset 1s ease';lp.style.strokeDashoffset=0}
var svg=document.querySelector('#line svg'),hit=document.getElementById('hit'),dot=document.getElementById('dot'),tip=document.getElementById('tip'),W=640,H=260,P=28,mx=Math.max.apply(null,v),mn=Math.min.apply(null,v);
function move(e){var r=svg.getBoundingClientRect(),px=(e.clientX-r.left)/r.width*W,i=Math.max(0,Math.min(v.length-1,Math.round((px-P)/((W-P*2)/(v.length-1))))),X=P+i*(W-P*2)/(v.length-1),Y=H-P-(v[i]-mn)/(mx-mn||1)*(H-P*2);dot.setAttribute('cx',X);dot.setAttribute('cy',Y);tip.textContent='Day '+(i+1)+' · '+money(v[i]);tip.style.left=(X/W*r.width+16)+'px';tip.style.top=(Y/H*r.height+44)+'px';tip.style.opacity=1}
hit.addEventListener('pointermove',move);hit.addEventListener('pointerdown',move);hit.addEventListener('pointerleave',function(){tip.style.opacity=0});
var base=Math.round(tot/48);document.getElementById('bars').innerHTML=barChart(DATA.channels.map(function(c){return{n:c.n,c:c.c,v:Math.round(base*c.w)}}));
document.getElementById('donut').innerHTML=donut();document.getElementById('leg').innerHTML=DATA.channels.map(function(c){return '<span><i style="background:'+c.c+'"></i>'+c.n+' '+Math.round(c.w*100)+'%</span>'}).join('')}
document.getElementById('seg').addEventListener('click',function(e){var b=e.target.closest('button');if(!b)return;range=+b.dataset.r;[].forEach.call(this.children,function(x){x.setAttribute('aria-pressed',x===b)});render()});
render()})();
</script></body></html>
"""

    private val DIAGRAM_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
html,body{height:100%;overflow:hidden;overscroll-behavior:none}
#stage{position:fixed;inset:0;touch-action:none;cursor:grab;background:radial-gradient(circle at 1px 1px,var(--line) 1px,transparent 0) 0 0/24px 24px}
#stage:active{cursor:grabbing}svg{width:100%;height:100%;display:block}
.node rect{fill:var(--surface);stroke:var(--line);stroke-width:1.5;transition:stroke .2s,fill .2s}.node text{fill:var(--text);font:600 14px var(--font);pointer-events:none}.node .sub{fill:var(--muted);font:400 11px var(--font)}
.node.hot rect{stroke:var(--ice);fill:var(--surface2)}.node.dim{opacity:.35}.edge{fill:none;stroke:var(--muted);stroke-width:1.6;opacity:.6;transition:opacity .2s,stroke .2s}.edge.hot{stroke:var(--ice);opacity:1;stroke-width:2.4}.edge.dim{opacity:.12}
.bar{position:fixed;top:calc(10px + env(safe-area-inset-top));left:12px;right:12px;display:flex;gap:8px;align-items:center;pointer-events:none}.bar b{font-family:var(--disp);margin-right:auto;pointer-events:auto;background:var(--surface);border:1px solid var(--line);padding:8px 14px;border-radius:12px}.bar button{pointer-events:auto}
.sheet{position:fixed;left:12px;right:12px;bottom:calc(12px + env(safe-area-inset-bottom));max-width:520px;margin:0 auto;background:var(--surface);border:1px solid var(--line);border-radius:18px;padding:16px;transform:translateY(130%);transition:transform .35s cubic-bezier(.2,.8,.2,1)}.sheet.on{transform:none}.sheet h3{font-size:1.1rem}.sheet p{margin:6px 0 0;color:var(--muted);font-size:.92rem}.sheet .x{position:absolute;right:8px;top:8px;min-height:36px;min-width:36px;padding:0}
</style></head><body>
<div id="stage"><svg id="svg" role="img" aria-label="Diagram"><g id="vp"></g></svg></div>
<div class="bar"><b>__TITLE__</b><button id="fit" aria-label="Fit to screen">Fit</button><button id="zi" aria-label="Zoom in">+</button><button id="zo" aria-label="Zoom out">−</button></div>
<div class="sheet" id="sheet" role="dialog" aria-label="Details"><button class="x" id="cl" aria-label="Close"><svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M18 6 6 18M6 6l12 12"/></svg></button><h3 id="st"></h3><p id="sd"></p><p id="sc"></p></div>
<script>
(function(){
/* DATA: edit nodes and edges; layout is automatic. */
var NODES=[{id:'client',t:'Client app',s:'UI',d:'What people touch. Renders state and sends intents.'},{id:'api',t:'API gateway',s:'Edge',d:'Authenticates requests and routes them to services.'},{id:'auth',t:'Auth service',s:'Identity',d:'Issues and verifies sessions.'},{id:'core',t:'Core service',s:'Logic',d:'Business rules and orchestration.'},{id:'db',t:'Database',s:'Storage',d:'Source of truth for records.'},{id:'cache',t:'Cache',s:'Speed',d:'Keeps hot reads close.'},{id:'queue',t:'Job queue',s:'Async',d:'Defers slow work like email and exports.'},{id:'worker',t:'Workers',s:'Async',d:'Process queued jobs and write results back.'}];
var EDGES=[['client','api'],['api','auth'],['api','core'],['core','db'],['core','cache'],['core','queue'],['queue','worker'],['worker','db']];
var NW=150,NH=56,GX=70,GY=26,GAP=18,LY=52,V=window.innerWidth<window.innerHeight,NS='http://www.w3.org/2000/svg',vp=document.getElementById('vp'),svg=document.getElementById('svg'),sheet=document.getElementById('sheet');
var layer={};NODES.forEach(function(n){layer[n.id]=0});for(var k=0;k<NODES.length;k++){EDGES.forEach(function(e){if(layer[e[1]]<layer[e[0]]+1)layer[e[1]]=layer[e[0]]+1})}
var cols={};NODES.forEach(function(n){(cols[layer[n.id]]=cols[layer[n.id]]||[]).push(n)});var pos={},maxH=0;Object.keys(cols).forEach(function(c){maxH=Math.max(maxH,cols[c].length)});
Object.keys(cols).forEach(function(c){var list=cols[c];list.forEach(function(n,i){if(V){var o=(maxH-list.length)*(NW+GAP)/2;pos[n.id]={x:o+i*(NW+GAP),y:c*(NH+LY)}}else{var q=(maxH-list.length)*(NH+GY)/2;pos[n.id]={x:c*(NW+GX),y:q+i*(NH+GY)}}})});
function el(t,a,p){var e=document.createElementNS(NS,t);for(var k in a)e.setAttribute(k,a[k]);(p||vp).appendChild(e);return e}
var edgeEls=EDGES.map(function(e){var a=pos[e[0]],b=pos[e[1]],d;if(V){var x1=a.x+NW/2,y1=a.y+NH,x2=b.x+NW/2,y2=b.y,my=(y1+y2)/2;d='M'+x1+' '+y1+'C'+x1+' '+my+' '+x2+' '+my+' '+x2+' '+y2}else{var x3=a.x+NW,y3=a.y+NH/2,x4=b.x,y4=b.y+NH/2,mx=(x3+x4)/2;d='M'+x3+' '+y3+'C'+mx+' '+y3+' '+mx+' '+y4+' '+x4+' '+y4}return{e:e,el:el('path',{'class':'edge',d:d})}});
var nodeEls={};NODES.forEach(function(n){var g=el('g',{'class':'node',transform:'translate('+pos[n.id].x+' '+pos[n.id].y+')',tabindex:0,role:'button','aria-label':n.t});el('rect',{width:NW,height:NH,rx:14},g);var t=el('text',{x:14,y:24},g);t.textContent=n.t;var s=el('text',{x:14,y:42,'class':'sub'},g);s.textContent=n.s;nodeEls[n.id]=g;
g.addEventListener('click',function(ev){ev.stopPropagation();if(moved)return;pick(n.id)});g.addEventListener('keydown',function(ev){if(ev.key==='Enter'||ev.key===' '){ev.preventDefault();pick(n.id)}})});
var T={x:0,y:0,k:1};function apply(){vp.setAttribute('transform','translate('+T.x+' '+T.y+') scale('+T.k+')')}
function fit(){var r=svg.getBoundingClientRect(),nc=Object.keys(cols).length,w=V?maxH*(NW+GAP)-GAP:nc*(NW+GX)-GX,h=V?nc*(NH+LY)-LY:maxH*(NH+GY)-GY,k=Math.min((r.width-40)/w,(r.height-180)/h,1.4);T.k=k;T.x=(r.width-w*k)/2;T.y=(r.height-h*k)/2-20;apply()}
function zoom(f,cx,cy){var r=svg.getBoundingClientRect();cx=cx===undefined?r.width/2:cx;cy=cy===undefined?r.height/2:cy;var nk=Math.max(.3,Math.min(3,T.k*f));T.x=cx-(cx-T.x)*(nk/T.k);T.y=cy-(cy-T.y)*(nk/T.k);T.k=nk;apply()}
var pts={},moved=false,sx0=0,sy0=0;var stage=document.getElementById('stage');
stage.addEventListener('pointerdown',function(e){pts[e.pointerId]={x:e.clientX,y:e.clientY};if(Object.keys(pts).length===1){moved=false;sx0=e.clientX;sy0=e.clientY}});
stage.addEventListener('pointermove',function(e){if(!pts[e.pointerId])return;if(!moved&&Math.hypot(e.clientX-sx0,e.clientY-sy0)>6){moved=true;try{stage.setPointerCapture(e.pointerId)}catch(x){}}if(!moved&&Object.keys(pts).length===1)return;var p=pts[e.pointerId],ids=Object.keys(pts);if(ids.length===1){T.x+=e.clientX-p.x;T.y+=e.clientY-p.y;apply()}else if(ids.length===2){var o=pts[ids[0]==e.pointerId?ids[1]:ids[0]],d0=Math.hypot(p.x-o.x,p.y-o.y);pts[e.pointerId]={x:e.clientX,y:e.clientY};var d1=Math.hypot(e.clientX-o.x,e.clientY-o.y);if(d0>0)zoom(d1/d0,(e.clientX+o.x)/2,(e.clientY+o.y)/2);return}pts[e.pointerId]={x:e.clientX,y:e.clientY}});
function up(e){delete pts[e.pointerId]}stage.addEventListener('pointerup',up);stage.addEventListener('pointercancel',up);
stage.addEventListener('wheel',function(e){e.preventDefault();zoom(e.deltaY<0?1.1:.9,e.clientX,e.clientY)},{passive:false});
stage.addEventListener('click',function(){if(moved){moved=false;return}clear()});
function clear(){sheet.classList.remove('on');Object.keys(nodeEls).forEach(function(k){nodeEls[k].setAttribute('class','node')});edgeEls.forEach(function(x){x.el.setAttribute('class','edge')})}
function pick(id){var rel={};rel[id]=1;edgeEls.forEach(function(x){var on=x.e[0]===id||x.e[1]===id;if(on){rel[x.e[0]]=1;rel[x.e[1]]=1}x.el.setAttribute('class','edge '+(on?'hot':'dim'))});Object.keys(nodeEls).forEach(function(k){nodeEls[k].setAttribute('class','node '+(k===id?'hot':rel[k]?'':'dim'))});
var n=NODES.filter(function(x){return x.id===id})[0],ins=EDGES.filter(function(e){return e[1]===id}).length,outs=EDGES.filter(function(e){return e[0]===id}).length;document.getElementById('st').textContent=n.t;document.getElementById('sd').textContent=n.d;document.getElementById('sc').textContent=ins+' incoming · '+outs+' outgoing';sheet.classList.add('on')}
document.getElementById('cl').onclick=clear;document.getElementById('fit').onclick=fit;document.getElementById('zi').onclick=function(){zoom(1.25)};document.getElementById('zo').onclick=function(){zoom(.8)};
window.addEventListener('resize',fit);fit()})();
</script></body></html>
"""

    private val QUIZ_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
main{max-width:560px;margin:0 auto;padding:20px 16px 40px;min-height:100vh;display:flex;flex-direction:column;gap:18px}
.head{display:flex;align-items:center;gap:12px}.head b{font-family:var(--disp);margin-right:auto}.prog{height:6px;background:var(--line);border-radius:6px;overflow:hidden}.prog i{display:block;height:100%;width:0;background:linear-gradient(90deg,var(--cobalt),var(--ice));transition:width .4s}
.card{background:var(--surface);border:1px solid var(--line);border-radius:20px;padding:22px;animation:in .4s ease both}@keyframes in{from{opacity:0;transform:translateY(12px)}}
.q{font:600 clamp(1.25rem,5vw,1.6rem)/1.3 var(--disp);margin-bottom:16px}.opts{display:grid;gap:10px}
.opt{text-align:left;min-height:54px;padding:12px 16px;border-radius:14px;display:flex;gap:12px;align-items:center}.opt kbd{font:600 .8rem var(--font);width:26px;height:26px;border-radius:8px;display:grid;place-items:center;background:var(--bg);color:var(--muted);flex:none}
.opt.ok{border-color:var(--ok);background:color-mix(in srgb,var(--ok) 18%,var(--surface2))}.opt.no{border-color:var(--bad);background:color-mix(in srgb,var(--bad) 16%,var(--surface2))}.opt[disabled]{cursor:default}
.fb{margin-top:14px;color:var(--muted);min-height:2.6em;font-size:.95rem}.row{display:flex;gap:10px;margin-top:6px}.row button{flex:1}
.score{font:700 4rem var(--disp);text-align:center;background:linear-gradient(100deg,var(--cobalt),var(--ice));-webkit-background-clip:text;background-clip:text;color:transparent}.center{text-align:center}.muted{color:var(--muted)}
.toast{position:fixed;left:50%;bottom:calc(20px + env(safe-area-inset-bottom));transform:translate(-50%,20px);background:var(--text);color:var(--bg);padding:10px 18px;border-radius:999px;opacity:0;transition:.3s;pointer-events:none}.toast.on{opacity:1;transform:translate(-50%,0)}
</style></head><body>
<main><div class="head"><b>__TITLE__</b><span class="muted" id="best"></span></div><div class="prog" role="progressbar" aria-label="Progress"><i id="bar"></i></div><div id="view" aria-live="polite"></div></main><div class="toast" id="toast" role="status"></div>
<script>
(function(){
/* DATA: edit the questions. a = index of the correct option. */
var QS=[{q:'Which planet is known as the Red Planet?',o:['Venus','Mars','Jupiter','Mercury'],a:1,w:'Mars looks red because of iron oxide on its surface.'},{q:'How many minutes are in a day?',o:['1,240','1,440','1,640','2,400'],a:1,w:'24 hours × 60 minutes = 1,440.'},{q:'Which of these is a primary colour of light?',o:['Yellow','Green','Purple','Orange'],a:1,w:'Red, green and blue are the primary colours of light.'},{q:'What is the largest ocean on Earth?',o:['Atlantic','Indian','Arctic','Pacific'],a:3,w:'The Pacific covers about a third of the planet.'},{q:'What does CPU stand for?',o:['Central Processing Unit','Computer Personal Unit','Core Program Utility','Central Program Usage'],a:0,w:'It is the main processor of a computer.'}];
var KEY='aio_quiz_best_'+document.title,i=0,score=0,locked=false,view=document.getElementById('view'),bar=document.getElementById('bar'),best=0,toast=document.getElementById('toast');
try{best=+localStorage.getItem(KEY)||0}catch(e){}function showBest(){document.getElementById('best').textContent=best?'Best '+best+'/'+QS.length:''}showBest();
function esc(s){return String(s).replace(/[&<>"]/g,function(c){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]})}
function ask(){locked=false;var q=QS[i];bar.style.width=(i/QS.length*100)+'%';view.innerHTML='<div class="card"><div class="muted" style="margin-bottom:8px">Question '+(i+1)+' of '+QS.length+'</div><div class="q">'+esc(q.q)+'</div><div class="opts">'+q.o.map(function(o,k){return '<button class="opt" data-k="'+k+'"><kbd>'+'ABCD'[k]+'</kbd>'+esc(o)+'</button>'}).join('')+'</div><div class="fb" id="fb"></div><div class="row"><button class="primary" id="next" hidden>Next</button></div></div>'}
function pick(k){if(locked)return;locked=true;var q=QS[i],ok=k===q.a;if(ok)score++;[].forEach.call(view.querySelectorAll('.opt'),function(b,n){b.disabled=true;if(n===q.a)b.classList.add('ok');else if(n===k)b.classList.add('no')});document.getElementById('fb').textContent=(ok?'Correct. ':'Not quite. ')+q.w;try{if(navigator.vibrate)navigator.vibrate(ok?15:[30,40,30])}catch(e){}var nx=document.getElementById('next');nx.hidden=false;nx.textContent=i===QS.length-1?'See results':'Next';nx.focus()}
function done(){bar.style.width='100%';if(score>best){best=score;try{localStorage.setItem(KEY,best)}catch(e){}showBest()}var pct=Math.round(score/QS.length*100),msg=pct===100?'Perfect run.':pct>=60?'Nicely done.':'Good start. Try again?';
view.innerHTML='<div class="card center"><div class="score">'+score+'/'+QS.length+'</div><p class="q">'+msg+'</p><div class="row"><button id="again">Play again</button><button class="primary" id="share">Copy result</button></div></div>';
document.getElementById('again').onclick=function(){i=0;score=0;ask()};document.getElementById('share').onclick=function(){var t=document.title+': I scored '+score+'/'+QS.length+'!';try{navigator.clipboard.writeText(t).then(function(){say('Copied')},function(){say('Copy not available')})}catch(e){say('Copy not available')}}}
function say(t){toast.textContent=t;toast.classList.add('on');setTimeout(function(){toast.classList.remove('on')},1500)}
view.addEventListener('click',function(e){var b=e.target.closest('.opt');if(b)return pick(+b.dataset.k);if(e.target.id==='next'){if(i===QS.length-1)done();else{i++;ask()}}});
document.addEventListener('keydown',function(e){var k='abcd'.indexOf(e.key.toLowerCase());if(k>-1&&k<(QS[i]&&QS[i].o.length)&&!locked&&document.getElementById('fb'))pick(k);else if(e.key==='Enter'){var n=document.getElementById('next');if(n&&!n.hidden)n.click()}});
ask()})();
</script></body></html>
"""

    private val SIMULATION_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%}
body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
</style>
<style>
html,body{height:100%;overflow:hidden;overscroll-behavior:none;touch-action:none}
canvas{position:fixed;inset:0;width:100%;height:100%;background:radial-gradient(120% 100% at 50% 0,#0f1b3d,var(--bg))}
@media (prefers-color-scheme:light){canvas{background:radial-gradient(120% 100% at 50% 0,#DCE6FF,var(--bg))}}
.hud{position:fixed;top:calc(10px + env(safe-area-inset-top));left:12px;right:12px;display:flex;gap:8px;align-items:center;pointer-events:none}.hud b{font-family:var(--disp);margin-right:auto;background:var(--surface);border:1px solid var(--line);padding:8px 14px;border-radius:12px;pointer-events:auto}.hud button{pointer-events:auto}
.stat{position:fixed;left:14px;top:calc(64px + env(safe-area-inset-top));font:12px var(--font);color:var(--muted);font-variant-numeric:tabular-nums}
.panel{position:fixed;left:12px;right:12px;bottom:calc(12px + env(safe-area-inset-bottom));max-width:520px;margin:0 auto;background:color-mix(in srgb,var(--surface) 92%,transparent);backdrop-filter:blur(14px);border:1px solid var(--line);border-radius:18px;padding:14px 16px;display:grid;gap:8px}
.panel label{display:grid;grid-template-columns:90px 1fr 42px;align-items:center;gap:10px;font-size:.85rem;color:var(--muted)}.panel output{text-align:right;color:var(--text);font-variant-numeric:tabular-nums}
input[type=range]{width:100%;min-height:36px;accent-color:var(--cobalt)}.presets{display:flex;gap:8px;flex-wrap:wrap}.presets button{min-height:36px;font-size:.85rem;padding:0 12px}
</style></head><body>
<canvas id="c" aria-label="Flocking simulation"></canvas>
<div class="hud"><b>__TITLE__</b><button id="pp" aria-label="Pause">Pause</button><button id="st" aria-label="Step one frame">Step</button><button id="rs" aria-label="Reset">Reset</button></div>
<div class="stat" id="stat"></div>
<div class="panel"><label>Boids<input id="n" type="range" min="20" max="400" value="160"><output id="no"></output></label><label>Cohesion<input id="co" type="range" min="0" max="100" value="45"><output id="coo"></output></label><label>Alignment<input id="al" type="range" min="0" max="100" value="60"><output id="alo"></output></label><label>Separation<input id="se" type="range" min="0" max="100" value="55"><output id="seo"></output></label><div class="presets"><button data-p="calm">Calm</button><button data-p="swarm">Swarm</button><button data-p="storm">Storm</button></div></div>
<script>
(function(){
var cv=document.getElementById('c'),cx=cv.getContext('2d'),W=0,H=0,dpr=1,B=[],paused=false,stepOnce=false,mouse=null,MAX=400;
function size(){dpr=Math.min(window.devicePixelRatio||1,2);W=window.innerWidth;H=window.innerHeight;cv.width=W*dpr;cv.height=H*dpr;cx.setTransform(dpr,0,0,dpr,0,0)}
function ${'$'}(id){return document.getElementById(id)}var P={n:160,co:.45,al:.6,se:.55};
function sync(){${'$'}('no').textContent=P.n;${'$'}('coo').textContent=Math.round(P.co*100);${'$'}('alo').textContent=Math.round(P.al*100);${'$'}('seo').textContent=Math.round(P.se*100)}
function spawn(){B=[];for(var i=0;i<MAX;i++){var a=Math.random()*6.283;B.push({x:Math.random()*W,y:Math.random()*H,vx:Math.cos(a)*2,vy:Math.sin(a)*2})}}
function tick(){var n=Math.min(P.n,B.length),R=64,R2=R*R,S=22,S2=S*S,sp=2.6;
for(var i=0;i<n;i++){var b=B[i],cxs=0,cys=0,ax=0,ay=0,sx=0,sy=0,c=0;for(var j=0;j<n;j++){if(i===j)continue;var o=B[j],dx=o.x-b.x,dy=o.y-b.y,d=dx*dx+dy*dy;if(d<R2){cxs+=o.x;cys+=o.y;ax+=o.vx;ay+=o.vy;c++;if(d<S2){sx-=dx;sy-=dy}}}
if(c){b.vx+=((cxs/c-b.x)*.0009*P.co*10)+((ax/c-b.vx)*.05*P.al)+sx*.002*P.se*10;b.vy+=((cys/c-b.y)*.0009*P.co*10)+((ay/c-b.vy)*.05*P.al)+sy*.002*P.se*10}
if(mouse){var mx=mouse.x-b.x,my=mouse.y-b.y,md=mx*mx+my*my;if(md<14000){b.vx-=mx*.0009;b.vy-=my*.0009}}
var v=Math.hypot(b.vx,b.vy)||1;if(v>sp){b.vx=b.vx/v*sp;b.vy=b.vy/v*sp}else if(v<1.2){b.vx=b.vx/v*1.2;b.vy=b.vy/v*1.2}
b.x+=b.vx;b.y+=b.vy;if(b.x<-10)b.x=W+10;else if(b.x>W+10)b.x=-10;if(b.y<-10)b.y=H+10;else if(b.y>H+10)b.y=-10}}
var fps=60,lt=performance.now(),acc=0,fc=0;
function draw(){cx.clearRect(0,0,W,H);var n=Math.min(P.n,B.length);for(var i=0;i<n;i++){var b=B[i],a=Math.atan2(b.vy,b.vx),hue=190+(a/6.283)*70;cx.save();cx.translate(b.x,b.y);cx.rotate(a);cx.fillStyle='hsl('+hue+',90%,68%)';cx.beginPath();cx.moveTo(7,0);cx.lineTo(-5,4);cx.lineTo(-3,0);cx.lineTo(-5,-4);cx.closePath();cx.fill();cx.restore()}
if(mouse){cx.strokeStyle='rgba(159,232,255,.5)';cx.beginPath();cx.arc(mouse.x,mouse.y,40,0,6.283);cx.stroke()}}
function loop(t){var dt=t-lt;lt=t;acc+=dt;fc++;if(acc>500){fps=Math.round(fc*1000/acc);acc=0;fc=0;${'$'}('stat').textContent=Math.min(P.n,B.length)+' boids · '+fps+' fps'+(paused?' · paused':'')}
if(!paused||stepOnce){tick();stepOnce=false}draw();requestAnimationFrame(loop)}
['n','co','al','se'].forEach(function(id){${'$'}(id).addEventListener('input',function(){var v=+this.value;if(id==='n')P.n=v;else P[id]=v/100;sync()})});
var PRE={calm:[120,30,70,60],swarm:[320,80,40,30],storm:[400,10,20,90]};
document.querySelector('.presets').addEventListener('click',function(e){var p=PRE[e.target.dataset.p];if(!p)return;P.n=p[0];P.co=p[1]/100;P.al=p[2]/100;P.se=p[3]/100;${'$'}('n').value=p[0];${'$'}('co').value=p[1];${'$'}('al').value=p[2];${'$'}('se').value=p[3];sync()});
${'$'}('pp').onclick=function(){paused=!paused;this.textContent=paused?'Play':'Pause'};${'$'}('st').onclick=function(){paused=true;${'$'}('pp').textContent='Play';stepOnce=true};${'$'}('rs').onclick=function(){spawn()};
cv.addEventListener('pointermove',function(e){mouse={x:e.clientX,y:e.clientY}});cv.addEventListener('pointerdown',function(e){mouse={x:e.clientX,y:e.clientY}});cv.addEventListener('pointerup',function(){mouse=null});cv.addEventListener('pointerleave',function(){mouse=null});
window.addEventListener('resize',size);size();spawn();sync();requestAnimationFrame(loop)})();
</script></body></html>
"""

    private val MUSIC_PLAYER_HTML: String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"><title>__TITLE__</title>
<style>
:root{--bg:#FFFFFF;--surface:#F7F7F8;--surface2:#F0F0F2;--line:#ECECEF;--text:#111318;--muted:#767A86;--orange:#FF5722;--orange-soft:rgba(255,87,34,.12);--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;height:100%;background:var(--bg);color:var(--text);font-family:var(--font);overflow:hidden;-webkit-text-size-adjust:100%}
button{font:inherit;color:inherit;background:none;border:0;padding:0;cursor:pointer;display:inline-flex;align-items:center;justify-content:center}
.shell{display:flex;flex-direction:column;height:100%;padding-top:max(10px,var(--aio-safe-top,env(safe-area-inset-top,10px)))}
.topbar{display:flex;align-items:center;padding:8px 18px 6px;gap:10px}
.topbar h1{font-size:28px;font-weight:700;letter-spacing:-.02em;margin:0 auto 0 0}
.iconbtn{width:42px;height:42px;border-radius:999px;color:var(--text)}
.iconbtn:active{background:var(--surface2)}
.tabs{display:flex;align-items:center;gap:22px;padding:4px 18px 0;border-bottom:1px solid var(--line);overflow-x:auto;scrollbar-width:none}
.tabs::-webkit-scrollbar{display:none}
.tab{position:relative;padding:10px 2px 12px;font-size:15px;font-weight:500;color:var(--muted);white-space:nowrap}
.tab.on{color:var(--text);font-weight:600}
.tab.on::after{content:"";position:absolute;left:0;right:0;bottom:0;height:2.5px;border-radius:99px;background:var(--orange)}
.actionbar{display:flex;align-items:center;gap:10px;padding:12px 18px 8px}
.shufflebtn{display:inline-flex;align-items:center;gap:10px;padding:6px 4px;font-size:14.5px;font-weight:600;color:var(--text)}
.shuffleico{width:28px;height:28px;border-radius:999px;background:var(--orange-soft);color:var(--orange);display:grid;place-items:center}
.countpill{margin-left:auto;font-size:12.5px;color:var(--muted);font-weight:500}
.permcard{margin:4px 18px 10px;padding:12px 14px;border-radius:16px;background:linear-gradient(135deg,#FFF5F2,#FFF);border:1px solid rgba(255,87,34,.22);display:flex;align-items:center;gap:12px}
.permcard b{font-size:13.5px;display:block}.permcard span{font-size:12px;color:var(--muted)}
.permbtn{background:var(--orange);color:#fff;font-size:12.5px;font-weight:600;padding:9px 14px;border-radius:999px;white-space:nowrap;margin-left:auto}
.list{flex:1;overflow-y:auto;padding:2px 10px 96px}
.row{display:flex;align-items:center;gap:12px;padding:8px 8px;border-radius:14px;width:100%;text-align:left;min-height:64px}
.row:active{background:var(--surface)}
.art{width:48px;height:48px;border-radius:12px;background:linear-gradient(135deg,#FF8A65,#FF5722);color:#fff;display:grid;place-items:center;flex:none;overflow:hidden;font-weight:700;font-size:15px}
.art img{width:100%;height:100%;object-fit:cover;display:block}
.meta{flex:1;min-width:0}
.title{font-size:15px;font-weight:600;color:var(--text);white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.row.playing .title{color:var(--orange)}
.sub{font-size:12.5px;color:var(--muted);margin-top:2px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.eq{display:inline-flex;align-items:flex-end;gap:2px;height:14px;margin-right:4px}
.eq i{width:2.5px;background:var(--orange);border-radius:2px;animation:eq .7s ease-in-out infinite alternate}
.eq i:nth-child(2){animation-delay:.2s}.eq i:nth-child(3){animation-delay:.4s}
@keyframes eq{from{height:4px}to{height:14px}}
.mini{position:fixed;left:0;right:0;bottom:0;background:rgba(255,255,255,.97);backdrop-filter:blur(16px);border-top:1px solid var(--line);padding:10px 16px calc(10px + var(--aio-safe-bottom,env(safe-area-inset-bottom,0px)));z-index:20}
.minibar{position:absolute;top:-1px;left:0;right:0;height:2px;background:var(--line)}
.minibar i{display:block;height:100%;width:0;background:var(--orange);transition:width .25s linear}
.minirow{display:flex;align-items:center;gap:12px}
.miniart{width:44px;height:44px;border-radius:10px;background:linear-gradient(135deg,#FF8A65,#FF5722);color:#fff;display:grid;place-items:center;overflow:hidden;flex:none;font-weight:700}
.miniart img{width:100%;height:100%;object-fit:cover}
.minibtn{width:40px;height:40px;border-radius:999px;color:var(--text)}
.sheet{position:fixed;inset:0;background:radial-gradient(circle at 50% 34%,rgba(255,112,67,.18) 0%,#FFFFFF 62%);z-index:40;display:flex;flex-direction:column;padding:max(14px,var(--aio-safe-top,env(safe-area-inset-top,14px))) 24px calc(22px + var(--aio-safe-bottom,env(safe-area-inset-bottom,0px)));transform:translateY(100%);transition:transform .32s cubic-bezier(.2,.85,.25,1);pointer-events:none}
.sheet.open{transform:translateY(0);pointer-events:auto}
.shhead{display:flex;align-items:center;justify-content:space-between;margin-bottom:14px}
.coverwrap{flex:1;display:flex;align-items:center;justify-content:center;min-height:0;padding:8px 0}
.cover{width:min(76vw,310px);aspect-ratio:1/1;border-radius:26px;background:linear-gradient(145deg,#FF8A65,#FF5722);box-shadow:0 24px 56px rgba(255,87,34,.24);overflow:hidden;display:grid;place-items:center;color:#fff;font-size:48px;font-weight:800}
.cover img{width:100%;height:100%;object-fit:cover}
.npmeta{text-align:center;margin:10px 0 18px}
.npmeta h2{font-size:21px;font-weight:700;margin:0 0 4px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.npmeta p{font-size:14px;color:var(--muted);margin:0}
.scrub{width:100%;accent-color:var(--orange);height:4px;margin:6px 0}
.times{display:flex;justify-content:space-between;font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums;margin-bottom:16px}
.ctrls{display:flex;align-items:center;justify-content:space-between;padding:4px 8px 10px}
.playbig{width:64px;height:64px;border-radius:999px;background:var(--orange);color:#fff;box-shadow:0 10px 26px rgba(255,87,34,.35)}
.ctrlbtn{width:46px;height:46px;border-radius:999px;color:var(--text)}
.ctrlbtn.on{color:var(--orange)}
.searchpop{position:fixed;inset:0;background:#fff;z-index:50;display:none;flex-direction:column;padding:max(14px,var(--aio-safe-top,14px)) 16px 16px}
.searchpop.open{display:flex}
.searchrow{display:flex;align-items:center;gap:8px;margin-bottom:12px}
.searchbox{flex:1;height:44px;border-radius:999px;background:var(--surface2);border:0;padding:0 16px;font:inherit;outline:none}
.groupcard{padding:12px 14px;border-radius:14px;background:var(--surface);margin:6px 8px;display:flex;align-items:center;justify-content:space-between}
</style></head><body>
<div class="shell">
  <header class="topbar">
    <h1>__TITLE__</h1>
    <button class="iconbtn" id="searchOpen" aria-label="Search online & local"><svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg></button>
    <button class="iconbtn" id="rescanBtn" aria-label="Scan local audio"><svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M21 12a9 9 0 1 1-2.64-6.36"/><path d="M21 3v6h-6"/></svg></button>
  </header>
  <nav class="tabs" role="tablist">
    <button class="tab on" data-tab="track">Track</button>
    <button class="tab" data-tab="artist">Artist</button>
    <button class="tab" data-tab="album">Album</button>
    <button class="tab" data-tab="online">Online</button>
  </nav>
  <div class="actionbar">
    <button class="shufflebtn" id="shuffleAll"><span class="shuffleico"><svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor"><polygon points="6,4 20,12 6,20"/></svg></span>Shuffle playback</button>
    <span class="countpill" id="countLabel">0 songs</span>
  </div>
  <div class="permcard" id="permCard" style="display:none">
    <div><b>Access Phone Music</b><span>Play local MP3, FLAC &amp; M4A tracks with lockscreen controls.</span></div>
    <button class="permbtn" id="grantBtn">Scan Library</button>
  </div>
  <main class="list" id="list"></main>
</div>

<div class="mini" id="miniBar">
  <div class="minibar"><i id="miniProg"></i></div>
  <div class="minirow">
    <div class="miniart" id="miniArt">♪</div>
    <div class="meta" id="openSheet" style="cursor:pointer">
      <div class="title" id="miniTitle">Tap a song to play</div>
      <div class="sub" id="miniSub">AIO Native Media Engine</div>
    </div>
    <button class="minibtn" id="miniToggle" aria-label="Play or pause"><svg id="miniIco" width="22" height="22" viewBox="0 0 24 24" fill="currentColor"><polygon points="6,4 20,12 6,20"/></svg></button>
    <button class="minibtn" id="miniNext" aria-label="Next"><svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor"><polygon points="5,4 15,12 5,20"/><rect x="17" y="4" width="2.5" height="16"/></svg></button>
  </div>
</div>

<section class="sheet" id="npSheet" aria-label="Now Playing">
  <div class="shhead">
    <button class="iconbtn" id="closeSheet" aria-label="Collapse"><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="m6 9 6 6 6-6"/></svg></button>
    <span style="font-size:13px;font-weight:600;color:var(--muted)" id="npSource">NOW PLAYING</span>
    <button class="iconbtn" id="shareTrack" aria-label="Share"><svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8"/><polyline points="16 6 12 2 8 6"/><line x1="12" y1="2" x2="12" y2="15"/></svg></button>
  </div>
  <div class="coverwrap"><div class="cover" id="npArt">♪</div></div>
  <div class="npmeta"><h2 id="npTitle">Select a Track</h2><p id="npArtist">Local &amp; Online Music</p></div>
  <input class="scrub" id="scrub" type="range" min="0" max="1000" value="0">
  <div class="times"><span id="tCur">0:00</span><span id="tDur">0:00</span></div>
  <div class="ctrls">
    <button class="ctrlbtn" id="repeatBtn" aria-label="Repeat"><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><polyline points="17 1 21 5 17 9"/><path d="M3 11V9a4 4 0 0 1 4-4h14"/><polyline points="7 23 3 19 7 15"/><path d="M21 13v2a4 4 0 0 1-4 4H3"/></svg></button>
    <button class="ctrlbtn" id="prevBtn" aria-label="Previous"><svg width="24" height="24" viewBox="0 0 24 24" fill="currentColor"><rect x="4.5" y="4" width="2.5" height="16"/><polygon points="19,4 9,12 19,20"/></svg></button>
    <button class="playbig" id="bigToggle" aria-label="Play or pause"><svg id="bigIco" width="28" height="28" viewBox="0 0 24 24" fill="currentColor"><polygon points="6,4 20,12 6,20"/></svg></button>
    <button class="ctrlbtn" id="nextBtn" aria-label="Next"><svg width="24" height="24" viewBox="0 0 24 24" fill="currentColor"><polygon points="5,4 15,12 5,20"/><rect x="17" y="4" width="2.5" height="16"/></svg></button>
    <button class="ctrlbtn" id="shuffleBtn" aria-label="Shuffle"><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><polyline points="16 3 21 3 21 8"/><line x1="4" y1="20" x2="21" y2="3"/><polyline points="21 16 21 21 16 21"/><line x1="15" y1="15" x2="21" y2="21"/></svg></button>
  </div>
</section>

<div class="searchpop" id="searchPop">
  <div class="searchrow">
    <button class="iconbtn" id="searchBack" aria-label="Back"><svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="m15 18-6-6 6-6"/></svg></button>
    <input class="searchbox" id="searchInput" placeholder="Search online songs, artists, or local tracks...">
    <button class="permbtn" id="searchGo" style="margin:0">Search</button>
  </div>
  <main class="list" id="searchResults"></main>
</div>

<script>
(function(){
var AIO=window.AIO||null,tracks=[],onlineTracks=[],tab='track',st={currentTrack:null,isPlaying:false,positionMs:0,durationMs:0,shuffle:false,repeatMode:'off'};
var DEMO=[
  {id:'demo_1',title:'Sunlit Meridian',artist:'AIO Acoustic Synth',album:'Warm Session',durationMs:90000,uri:'synth:meridian',artwork:'',source:'synth',notes:[261.63,329.63,392.00,493.88,440.00,349.23]},
  {id:'demo_2',title:'Amber Horizon',artist:'AIO Acoustic Synth',album:'Warm Session',durationMs:96000,uri:'synth:amber',artwork:'',source:'synth',notes:[293.66,369.99,440.00,554.37,493.88,392.00]},
  {id:'demo_3',title:'Velvet Nocturne',artist:'AIO Ambient Quartet',album:'Late Paper',durationMs:108000,uri:'synth:velvet',artwork:'',source:'synth',notes:[220.00,261.63,329.63,392.00,349.23,293.66]}
];
var list=document.getElementById('list'),permCard=document.getElementById('permCard'),npSheet=document.getElementById('npSheet'),searchPop=document.getElementById('searchPop');
var ac=null,synthTimer=null,synthStart=0,synthPauseOffset=0,synthTrack=null,synthPlaying=false;
function esc(s){return String(s||'').replace(/[&<>"]/g,function(c){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]})}
function fmt(ms){var s=Math.max(0,Math.floor((ms||0)/1000)),m=Math.floor(s/60);return m+':'+('0'+(s%60)).slice(-2)}
function setArt(el,t){if(t&&t.artwork){el.innerHTML='<img src="'+esc(t.artwork)+'" alt="">'}else{el.textContent=(t&&t.title?t.title.charAt(0).toUpperCase():'♪')}}
function playIco(on){return on?'<rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/>':'<polygon points="7,4 20,12 7,20"/>'}
function isSynthActive(){return !!((st.currentTrack&&st.currentTrack.source==='synth')||synthTrack)}
function stopSynth(){
  if(synthPlaying&&synthTrack){synthPauseOffset=(Date.now()-synthStart)%(synthTrack.durationMs||90000)}
  synthPlaying=false;if(synthTimer){clearInterval(synthTimer);synthTimer=null}
}
function startSynth(track,resumeMs){
  stopSynth();
  var sameTrack=synthTrack&&synthTrack.id===track.id;
  synthTrack=track;
  var dur=track.durationMs||90000;
  var offset=(typeof resumeMs==='number')?Math.max(0,resumeMs%dur):(sameTrack?synthPauseOffset:0);
  synthPauseOffset=offset;
  synthPlaying=true;
  synthStart=Date.now()-offset;
  try{if(!ac)ac=new(window.AudioContext||window.webkitAudioContext)();if(ac.state==='suspended')ac.resume()}catch(_){}
  var notes=Array.isArray(track.notes)&&track.notes.length?track.notes:[261.63,329.63,392,493.88,440,349.23];
  var step=0;
  function pulse(){
    if(!synthPlaying||!ac)return;
    try{
      var now=ac.currentTime,o=ac.createOscillator(),g=ac.createGain();
      o.type='triangle';o.frequency.value=notes[step++%notes.length];
      g.gain.setValueAtTime(.001,now);g.gain.exponentialRampToValueAtTime(.075,now+.04);g.gain.exponentialRampToValueAtTime(.0001,now+.48);
      o.connect(g);g.connect(ac.destination);o.start(now);o.stop(now+.5);
    }catch(_){}
  }
  pulse();
  syncUI({currentTrack:synthTrack,isPlaying:true,positionMs:offset,durationMs:dur,shuffle:st.shuffle,repeatMode:st.repeatMode});
  var lastPulseBeat=-1;
  synthTimer=setInterval(function(){
    if(!synthPlaying||!synthTrack)return;
    var elapsed=Date.now()-synthStart;
    if(elapsed>=dur){
      if(st.repeatMode==='one'){synthStart=Date.now();elapsed=0;}
      else{stepList(1);return;}
    }
    var beat=Math.floor(elapsed/580);
    if(beat!==lastPulseBeat){lastPulseBeat=beat;pulse();}
    syncUI({currentTrack:synthTrack,isPlaying:true,positionMs:elapsed,durationMs:dur,shuffle:st.shuffle,repeatMode:st.repeatMode});
  },250);
}
function playListAt(arr,idx){
  var t=arr[idx];if(!t)return;
  if(AIO&&AIO.haptic)AIO.haptic('light');
  if(t.source==='synth'||!AIO||!AIO.media){
    if(AIO&&AIO.media&&AIO.media.pause)try{AIO.media.pause()}catch(_){}
    synthPauseOffset=0;
    startSynth(t,0);
    return;
  }
  stopSynth();synthTrack=null;synthPauseOffset=0;
  AIO.media.setQueue(arr,idx);
}
function stepList(dir){
  var src=activeSource();if(!src.length)return;
  if(!isSynthActive()&&AIO&&AIO.media){
    if(dir>=0)AIO.media.next();else AIO.media.prev();
    return;
  }
  var curId=st.currentTrack&&st.currentTrack.id;
  var idx=src.findIndex(function(item){return item.id===curId});
  var nextIdx;
  if(st.shuffle&&src.length>1){
    do{nextIdx=Math.floor(Math.random()*src.length)}while(nextIdx===idx);
  }else{
    nextIdx=(idx<0?0:(idx+dir+src.length)%src.length);
  }
  synthPauseOffset=0;
  playListAt(src,nextIdx);
}
function syncUI(s){
  if(!s)return;st=s;var t=s.currentTrack;
  document.getElementById('miniIco').innerHTML=playIco(s.isPlaying);
  document.getElementById('bigIco').innerHTML=playIco(s.isPlaying);
  document.getElementById('shuffleBtn').classList.toggle('on',!!s.shuffle);
  document.getElementById('repeatBtn').classList.toggle('on',s.repeatMode&&s.repeatMode!=='off');
  if(t){
    document.getElementById('miniTitle').textContent=t.title;document.getElementById('miniSub').textContent=t.artist;setArt(document.getElementById('miniArt'),t);
    document.getElementById('npTitle').textContent=t.title;document.getElementById('npArtist').textContent=t.artist+' · '+t.album;setArt(document.getElementById('npArt'),t);
    document.getElementById('npSource').textContent=(t.source==='online'?'ONLINE STREAM':t.source==='synth'?'SYNTH STUDIO':'ON DEVICE');
  }
  var dur=Math.max(1,s.durationMs||(t&&t.durationMs)||1),pct=Math.min(100,Math.max(0,(s.positionMs||0)/dur*100));
  document.getElementById('miniProg').style.width=pct+'%';
  document.getElementById('scrub').value=Math.round(pct*10);
  document.getElementById('tCur').textContent=fmt(s.positionMs||0);document.getElementById('tDur').textContent=fmt(dur);
  render();
}
function activeSource(){return tab==='online'?onlineTracks:(tracks.length?tracks:DEMO)}
function render(){
  var src=activeSource();document.getElementById('countLabel').textContent=src.length+(src.length===1?' song':' songs');
  if(tab==='artist'||tab==='album'){
    var map={};src.forEach(function(t){var k=tab==='artist'?t.artist:t.album;(map[k]=map[k]||[]).push(t)});
    list.innerHTML=Object.keys(map).sort().map(function(k){return '<div class="groupcard" data-grp="'+esc(k)+'"><div><div class="title">'+esc(k)+'</div><div class="sub">'+map[k].length+' tracks</div></div><span style="color:var(--orange);font-weight:600;font-size:13px">Play</span></div>'}).join('');
    return;
  }
  if(tab==='online'&&!onlineTracks.length){
    list.innerHTML='<div style="padding:36px 20px;text-align:center;color:var(--muted)"><p>Tap the search icon above to search & stream songs online.</p><button class="permbtn" id="openOnlineSearch">Search Online Music</button></div>';
    var b=document.getElementById('openOnlineSearch');if(b)b.onclick=function(){searchPop.classList.add('open');document.getElementById('searchInput').focus()};
    return;
  }
  list.innerHTML=src.map(function(t,i){
    var on=st.currentTrack&&st.currentTrack.id===t.id;
    var eq=on&&st.isPlaying?'<span class="eq"><i></i><i></i><i></i></span>':'';
    return '<button class="row'+(on?' playing':'')+'" data-idx="'+i+'"><div class="art">'+(t.artwork?'<img src="'+esc(t.artwork)+'" alt="">':esc(t.title.charAt(0).toUpperCase()))+'</div><div class="meta"><div class="title">'+eq+esc(t.title)+'</div><div class="sub">'+esc(t.artist)+' · '+fmt(t.durationMs)+'</div></div></button>';
  }).join('');
}
list.addEventListener('click',function(e){
  var r=e.target.closest('.row');if(r){playListAt(activeSource(),+r.dataset.idx);return}
  var g=e.target.closest('.groupcard');if(g){var k=g.dataset.grp,arr=activeSource().filter(function(t){return (tab==='artist'?t.artist:t.album)===k});if(arr.length)playListAt(arr,0)}
});
document.querySelectorAll('.tab').forEach(function(b){b.onclick=function(){document.querySelectorAll('.tab').forEach(function(x){x.classList.remove('on')});b.classList.add('on');tab=b.dataset.tab;render()}});
function scan(){
  if(!AIO||!AIO.media){render();return}
  AIO.media.scanLibrary().then(function(res){
    permCard.style.display=res&&!res.permissionGranted?'flex':'none';
    if(res&&Array.isArray(res.tracks))tracks=res.tracks;
    render();
  });
}
document.getElementById('grantBtn').onclick=function(){if(AIO&&AIO.media){AIO.media.requestPermission().then(function(ok){if(ok)scan()})}};
document.getElementById('rescanBtn').onclick=scan;
document.getElementById('shuffleAll').onclick=function(){var src=activeSource();if(!src.length)return;st.shuffle=true;if(AIO&&AIO.media)AIO.media.setShuffle(true);playListAt(src,Math.floor(Math.random()*src.length))};
function togglePlay(){
  if(!st.currentTrack&&!synthTrack){var src=activeSource();if(src.length)playListAt(src,0);return;}
  if(isSynthActive()){
    if(synthPlaying){
      stopSynth();
      syncUI({currentTrack:synthTrack,isPlaying:false,positionMs:synthPauseOffset,durationMs:(synthTrack&&synthTrack.durationMs)||90000,shuffle:st.shuffle,repeatMode:st.repeatMode});
    }else if(synthTrack){
      startSynth(synthTrack,synthPauseOffset);
    }else{
      playListAt(activeSource(),0);
    }
    return;
  }
  if(AIO&&AIO.media)AIO.media.toggle();
}
document.getElementById('miniToggle').onclick=togglePlay;document.getElementById('bigToggle').onclick=togglePlay;
document.getElementById('miniNext').onclick=function(){stepList(1)};document.getElementById('nextBtn').onclick=function(){stepList(1)};
document.getElementById('prevBtn').onclick=function(){stepList(-1)};
document.getElementById('shuffleBtn').onclick=function(){
  var nextShuffle=!st.shuffle;
  if(AIO&&AIO.media)AIO.media.setShuffle(nextShuffle);
  syncUI({currentTrack:st.currentTrack,isPlaying:st.isPlaying,positionMs:st.positionMs,durationMs:st.durationMs,shuffle:nextShuffle,repeatMode:st.repeatMode});
};
document.getElementById('repeatBtn').onclick=function(){
  var nxt=st.repeatMode==='off'?'all':st.repeatMode==='all'?'one':'off';
  if(AIO&&AIO.media)AIO.media.setRepeat(nxt);
  syncUI({currentTrack:st.currentTrack,isPlaying:st.isPlaying,positionMs:st.positionMs,durationMs:st.durationMs,shuffle:st.shuffle,repeatMode:nxt});
};
document.getElementById('scrub').addEventListener('change',function(){
  var dur=st.durationMs||(synthTrack&&synthTrack.durationMs)||1;
  var pos=Math.round((+this.value/1000)*dur);
  if(isSynthActive()){
    synthPauseOffset=pos;
    if(synthPlaying&&synthTrack){startSynth(synthTrack,pos)}
    else if(synthTrack){syncUI({currentTrack:synthTrack,isPlaying:false,positionMs:pos,durationMs:dur,shuffle:st.shuffle,repeatMode:st.repeatMode})}
    return;
  }
  if(AIO&&AIO.media)AIO.media.seekTo(pos);
});
document.getElementById('openSheet').onclick=function(){npSheet.classList.add('open')};document.getElementById('closeSheet').onclick=function(){npSheet.classList.remove('open')};
document.getElementById('shareTrack').onclick=function(){if(st.currentTrack&&AIO&&AIO.share)AIO.share(st.currentTrack.title,'Listening to '+st.currentTrack.title+' by '+st.currentTrack.artist)};
document.getElementById('searchOpen').onclick=function(){searchPop.classList.add('open');document.getElementById('searchInput').focus()};
document.getElementById('searchBack').onclick=function(){searchPop.classList.remove('open')};
function showSearchRows(box,combined,q){
  box.innerHTML=combined.length?combined.map(function(t,i){return '<button class="row" data-sidx="'+i+'"><div class="art">'+(t.artwork?'<img src="'+esc(t.artwork)+'" alt="">':'♪')+'</div><div class="meta"><div class="title">'+esc(t.title)+'</div><div class="sub">'+esc(t.artist)+' · '+(t.source==='online'?'Online Preview':t.source==='synth'?'Synth Studio':'On Device')+'</div></div></button>'}).join(''):'<p style="padding:18px;color:var(--muted)">No tracks matched "'+esc(q)+'".</p>';
  box.querySelectorAll('.row').forEach(function(b){b.onclick=function(){playListAt(combined,+b.dataset.sidx);searchPop.classList.remove('open')}});
}
function doSearch(){
  var q=document.getElementById('searchInput').value.trim(),box=document.getElementById('searchResults');if(!q)return;
  box.innerHTML='<p style="padding:18px;color:var(--muted)">Searching...</p>';
  var ql=q.toLowerCase(),loc=(tracks.length?tracks:DEMO).filter(function(t){return t.title.toLowerCase().indexOf(ql)>=0||t.artist.toLowerCase().indexOf(ql)>=0||t.album.toLowerCase().indexOf(ql)>=0});
  if(AIO&&AIO.media&&AIO.media.searchOnline){
    AIO.media.searchOnline(q).then(function(res){
      onlineTracks=(res&&res.tracks)||[];showSearchRows(box,loc.concat(onlineTracks),q);
    }).catch(function(){showSearchRows(box,loc,q)});
  }else{
    showSearchRows(box,loc,q);
  }
}
document.getElementById('searchGo').onclick=doSearch;document.getElementById('searchInput').addEventListener('keydown',function(e){if(e.key==='Enter')doSearch()});
if(AIO&&AIO.media&&AIO.media.onStateChange){AIO.media.onStateChange(function(nativeState){if(!isSynthActive())syncUI(nativeState)});AIO.media.getState().then(function(nativeState){if(nativeState&&nativeState.currentTrack)syncUI(nativeState)})}
scan();
})();
</script></body></html>
"""

}

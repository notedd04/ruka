export const TAU=Math.PI*2;
export const clamp=(v,a=0,b=1)=>v<a?a:v>b?b:v;
export const lerp=(a,b,p)=>a+(b-a)*p;
/** Seeded hash in [0,1). Same inputs, same number, on every device. */
export const hash=(a,b=0,c=0)=>{let h=(Math.imul(a|0,374761393)+Math.imul(b|0,668265263)+Math.imul(c|0,1442695041))|0;h=Math.imul(h^(h>>>13),1274126177);return((h^(h>>>16))>>>0)/4294967296};
export const noise=(x,seed=0)=>{const i=Math.floor(x),f=x-i,u=f*f*(3-2*f);return lerp(hash(i,seed),hash(i+1,seed),u)*2-1};
export const ease={
 linear:p=>p,
 in:p=>p*p*p,
 out:p=>1-(1-p)**3,
 inOut:p=>p<.5?4*p*p*p:1-(-2*p+2)**3/2,
 snap:p=>p===0||p===1?p:p<.5?2**(20*p-10)/2:(2-2**(10-20*p))/2,
 spring:p=>p<=0?0:p>=1?1:1-Math.exp(-6.5*p)*Math.cos(11*p)*(1-p),
 back:p=>1+2.7*(p-1)**3+1.7*(p-1)**2,
 steps:p=>Math.floor(p*6)/6};
export const mix=(a,b,p)=>{if(typeof a==='number'&&typeof b==='number')return lerp(a,b,p);
 if(/^#[0-9a-f]{6}$/i.test(a)&&/^#[0-9a-f]{6}$/i.test(b))return'#'+[1,3,5].map(i=>Math.round(clamp(lerp(parseInt(a.slice(i,i+2),16),parseInt(b.slice(i,i+2),16),p),0,255)).toString(16).padStart(2,'0')).join('');
 return p<.5?a:b};
export const length=c=>{let l=0;for(let i=1;i<c.length;i++)l+=Math.hypot(c[i][0]-c[i-1][0],c[i][1]-c[i-1][1]);return l};
export function resample(c,n){const total=length(c),out=[];let i=1,done=0;
 for(let k=0;k<n;k++){const d=total*k/(n-1);let s=0;while(i<c.length-1&&done+(s=Math.hypot(c[i][0]-c[i-1][0],c[i][1]-c[i-1][1]))<d){done+=s;i++}
  const a=c[i-1],b=c[i]||a;s=Math.hypot(b[0]-a[0],b[1]-a[1]);const q=s?clamp((d-done)/s):0;out.push([lerp(a[0],b[0],q),lerp(a[1],b[1],q)])}return out}
export const bounds=cs=>{let a=1/0,b=1/0,c=-1/0,d=-1/0;for(const k of cs)for(const[x,y]of k){a=Math.min(a,x);b=Math.min(b,y);c=Math.max(c,x);d=Math.max(d,y)}return[a,b,c,d]};


const polar=(f,n=240)=>[Array.from({length:n+1},(_,i)=>{const a=i/n*TAU-TAU/4,r=f(a,i%n);return[Math.cos(a)*r,Math.sin(a)*r]})];
/** Each shape returns contours centred on 0,0 with radius near 300. Register your own by adding a key. */
export const shapes={
 lines:({count=9,length=640,gap=60}={})=>Array.from({length:count},(_,j)=>Array.from({length:81},(_,i)=>[(i/80-.5)*length,(j-(count-1)/2)*gap])),
 circle:()=>polar(()=>300),
 // superformula: one equation, endless outlines
 super:({m=6,n1=1,n2=1.7,n3=1.7}={})=>{const c=polar(a=>Math.abs(Math.abs(Math.cos(m*a/4))**n2+Math.abs(Math.sin(m*a/4))**n3)**(-1/n1),480)[0],max=Math.max(...c.map(p=>Math.hypot(...p)))||1;return[c.map(([x,y])=>[x/max*320,y/max*320])]},
 // a mirrored mark that belongs to its seed
 sigil:({seed=1,arms=4}={})=>{const out=[];for(let i=0;i<3;i++){const p=Array.from({length:4},(_,k)=>[60+hash(seed,i,k)*250,(hash(seed,i,k+9)-.5)*Math.PI/arms*2.4]);for(let a=0;a<arms;a++){const t=a/arms*TAU;out.push(p.map(([r,o])=>[Math.cos(t+o)*r,Math.sin(t+o)*r]))}}return out},
 flower:({petals=7}={})=>polar(a=>225+110*Math.abs(Math.sin((a+TAU/4)*petals/2))**.6),
 star:({points=5,inner=.42}={})=>polar(a=>{const u=((a+TAU/4)/TAU*points)%1;return 330*(inner+(1-inner)*Math.abs(u*2-1)**1.6)}),
 spike:({points=18,seed=3}={})=>[Array.from({length:points*2+1},(_,i)=>{const k=i%(points*2),a=k/(points*2)*TAU,r=k%2?170+hash(k,seed)*60:270+hash(k,seed)*120;return[Math.cos(a)*r,Math.sin(a)*r]})],
 squircle:()=>polar(a=>285/(Math.abs(Math.cos(a))**4+Math.abs(Math.sin(a))**4)**.25),
 blob:({seed=1,wobble=.22}={})=>polar(a=>290*(1+wobble*(Math.sin(a*3+seed)*.6+Math.sin(a*5+seed*2.7)*.4))),
 heart:()=>[Array.from({length:241},(_,i)=>{const a=i/240*TAU;return[304*Math.sin(a)**3,-19*(13*Math.cos(a)-5*Math.cos(2*a)-2*Math.cos(3*a)-Math.cos(4*a))-30]})],
 bolt:()=>[[[60,-340],[-170,40],[-20,40],[-80,340],[180,-70],[20,-70],[60,-340]]],
 eye:()=>{const lid=s=>Array.from({length:81},(_,i)=>{const u=i/80;return[(u*2-1)*340*s,-Math.sin(u*Math.PI)*190*s]});return[[...lid(1),...lid(-1).slice(1)],polar(()=>85)[0]]},
 spiral:()=>[Array.from({length:400},(_,i)=>{const u=i/399,a=u*TAU*3.5;return[Math.cos(a)*(20+320*u),Math.sin(a)*(20+320*u)]})]};

// SVG path "d" to contours, with no DOM, so it runs in Node, workers and any WebView.
const ARGS={M:2,L:2,H:1,V:1,C:6,S:4,Q:4,T:2,A:7,Z:0};
function arc(x1,y1,rx,ry,rot,large,sweep,x2,y2){if(!rx||!ry)return[[x2,y2]];
 const f=rot*Math.PI/180,c=Math.cos(f),s=Math.sin(f),dx=(x1-x2)/2,dy=(y1-y2)/2,px=c*dx+s*dy,py=-s*dx+c*dy;rx=Math.abs(rx);ry=Math.abs(ry);
 const L=px*px/rx/rx+py*py/ry/ry;if(L>1){rx*=Math.sqrt(L);ry*=Math.sqrt(L)}
 const k=(large===sweep?-1:1)*Math.sqrt(Math.max(0,(rx*rx*ry*ry-rx*rx*py*py-ry*ry*px*px)/(rx*rx*py*py+ry*ry*px*px))),ux=k*rx*py/ry,uy=-k*ry*px/rx;
 const cx=c*ux-s*uy+(x1+x2)/2,cy=s*ux+c*uy+(y1+y2)/2,a0=Math.atan2((py-uy)/ry,(px-ux)/rx);let d=Math.atan2((-py-uy)/ry,(-px-ux)/rx)-a0;
 if(sweep&&d<0)d+=2*Math.PI;if(!sweep&&d>0)d-=2*Math.PI;
 return Array.from({length:32},(_,i)=>{const a=a0+d*(i+1)/32;return[cx+rx*Math.cos(a)*c-ry*Math.sin(a)*s,cy+rx*Math.cos(a)*s+ry*Math.sin(a)*c]})}
export function parsePath(d){
 const re=/[MLHVCSQTAZmlhvcsqtaz]|[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?/g;let m,i=0;const tk=[];while((m=re.exec(d)))tk.push(m[0]);
 const out=[];let cur=null,x=0,y=0,sx=0,sy=0,cmd='',cp=null,qp=null;
 const num=()=>{const v=parseFloat(tk[i++]);if(Number.isNaN(v))throw Error('bad path data near token '+i);return v};
 // arc flags may be written without separators, e.g. "011.5"
 const flag=()=>{const v=tk[i];if(v.length>1&&/^[01]/.test(v)){tk[i]=v.slice(1);return+v[0]}i++;return+v};
 const to=(a,b)=>{if(!cur){cur=[[x,y]];out.push(cur)}cur.push([a,b]);x=a;y=b};
 const bez=(p)=>{const s=[x,y],pts=[s,...p];for(let k=1;k<=24;k++){const t=k/24;let q=pts;while(q.length>1)q=q.slice(1).map((v,j)=>[q[j][0]+(v[0]-q[j][0])*t,q[j][1]+(v[1]-q[j][1])*t]);cur||(out.push(cur=[s]));cur.push(q[0])}[x,y]=p.at(-1)};
 while(i<tk.length){if(/[a-z]/i.test(tk[i]))cmd=tk[i++];else if(!cmd||cmd.toUpperCase()==='Z')throw Error('path data needs a command');
  const C=cmd.toUpperCase(),rel=cmd!==C,X=()=>num()+(rel?x:0),Y=()=>num()+(rel?y:0),P=()=>{const a=num(),b=num();return rel?[a+x,b+y]:[a,b]};
  if(!(C in ARGS))throw Error('unknown command '+cmd);let nc=null,nq=null;
  if(C==='M'){[x,y]=P();sx=x;sy=y;out.push(cur=[[x,y]]);cmd=rel?'l':'L'}
  else if(C==='Z'){if(cur)to(sx,sy);cur=null}
  else if(C==='L')to(...P());else if(C==='H')to(X(),y);else if(C==='V')to(x,Y());
  else if(C==='C'){const a=P(),b=P(),e=P();nc=b;bez([a,b,e])}
  else if(C==='S'){const a=cp?[2*x-cp[0],2*y-cp[1]]:[x,y],b=P(),e=P();nc=b;bez([a,b,e])}
  else if(C==='Q'){const a=P(),e=P();nq=a;bez([a,e])}
  else if(C==='T'){const a=qp?[2*x-qp[0],2*y-qp[1]]:[x,y],e=P();nq=a;bez([a,e])}
  else{const rx=num(),ry=num(),rot=num(),l=flag(),s=flag(),e=P();for(const p of arc(x,y,rx,ry,rot,l,s,...e))to(...p)}
  cp=nc;qp=nq}
 return out.filter(c=>c.length>1)}


const U=48,V=10;
// every solid is the same U by V grid of points, which is why any one can melt into any other
const grid=f=>{const out=[];for(let i=0;i<=U;i++)for(let j=0;j<=V;j++)out.push(f(i/U,j/V));return out};
const tube=(path,r)=>grid((u,v)=>{const a=path(u),b=path(u+.002);let T=[b[0]-a[0],b[1]-a[1],b[2]-a[2]];T=unit(T);const N=unit(cross(T,[0,0,1])),B=cross(T,N),c=Math.cos(v*TAU)*r,s=Math.sin(v*TAU)*r;return[0,1,2].map(k=>a[k]+N[k]*c+B[k]*s)});
const cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
const unit=a=>{const d=Math.hypot(...a)||1;return[a[0]/d,a[1]/d,a[2]/d]};
export const solids={
 torus:()=>tube(u=>[Math.cos(u*TAU)*220,Math.sin(u*TAU)*220,0],90),
 knot:()=>tube(u=>{const a=u*TAU,r=150+65*Math.cos(3*a);return[r*Math.cos(2*a),r*Math.sin(2*a),90*Math.sin(3*a)]},46),
 sphere:()=>grid((u,v)=>{const a=u*TAU,b=(v-.5)*Math.PI;return[270*Math.cos(b)*Math.cos(a),270*Math.sin(b),270*Math.cos(b)*Math.sin(a)]}),
 ribbon:()=>grid((u,v)=>{const a=u*TAU,w=(v-.5)*170,r=230+w*Math.cos(a*1.5);return[r*Math.cos(a),w*Math.sin(a*1.5),r*Math.sin(a)]}),
 wave:()=>grid((u,v)=>{const x=(u-.5)*640,z=(v-.5)*420;return[x,Math.sin(x*.018)*55+Math.cos(z*.022)*55,z]}),
 vase:()=>grid((u,v)=>{const a=u*TAU,r=120+85*Math.sin(v*5.2+.6);return[r*Math.cos(a),(v-.5)*500,r*Math.sin(a)]})};
/** Rotate, then apply a little perspective. Returns [x, y, z]. */
export function project([x,y,z],rx,ry,rz=0){let c=Math.cos(ry),s=Math.sin(ry);[x,z]=[x*c+z*s,z*c-x*s];c=Math.cos(rx);s=Math.sin(rx);[y,z]=[y*c-z*s,z*c+y*s];
 if(rz){c=Math.cos(rz);s=Math.sin(rz);[x,y]=[x*c-y*s,x*s+y*c]}const k=1100/(1100-z);return[x*k,y*k,z]}
/** pts are projected [x,y,z]; screen are where they land. style: cel, wire or dots. */
export function shadeSolid(pts,screen,{style='cel',color,shade,ink,alpha,width,scale}){
 const at=(i,j)=>i*(V+1)+j,faces=[];
 for(let i=0;i<U;i++)for(let j=0;j<V;j++){const q=[at(i,j),at(i+1,j),at(i+1,j+1),at(i,j+1)],[a,b,c,d]=q.map(n=>pts[n]),
   n=unit(cross([c[0]-a[0],c[1]-a[1],c[2]-a[2]],[d[0]-b[0],d[1]-b[1],d[2]-b[2]]));faces.push({q,z:(a[2]+b[2]+c[2]+d[2])/4,n})}
 if(style==='wire'){const rows=[];for(let j=0;j<=V;j++)rows.push(Array.from({length:U+1},(_,i)=>screen[at(i,j)]));
  const cols=[];for(let i=0;i<=U;i++)cols.push(screen.slice(at(i,0),at(i,V)+1));const w=Math.max(1,width*scale*.18);return[{contours:cols,stroke:mix(shade,color,.45),width:w,alpha},{contours:rows,stroke:color,width:w,alpha}]}
 faces.sort((a,b)=>a.z-b.z);
 if(style==='dots')return[{dots:pts.map((p,n)=>[screen[n][0],screen[n][1],Math.max(1,(2.5+p[2]/75)*scale*2)]),fill:color,alpha}];
 const ops=[];for(const{q,n}of faces){const ring=q.map(k=>screen[k]);ring.push(ring[0]);
  // light from the upper left; four flat tones, like a screen print
  const facing=n[2]<0?-1:1,lit=Math.max(0,facing*(n[0]*-.48+n[1]*-.6+n[2]*.64)),tone=Math.min(3,Math.floor(lit*4))/3,fill=mix(shade,color,tone);
  let op=ops.at(-1);
  if(!op||op.fill!==fill){op={contours:[],fill,stroke:ink||fill,width:ink?1.4:1,alpha,each:true};ops.push(op)}
  op.contours.push(ring)}return ops}



export const KEYED=['x','y','scale','rotate','opacity','color','width'];
/** Values at time u. Each key means "arrive here at `at` seconds", starting from the values before it. */
export function keyframes(base,keys,u,from=0){const v={...base};
 for(const k of keys||[]){const q=u>=k.at?1:(ease[k.ease]||ease.inOut)(clamp((u-from)/(k.at-from||1)));
  for(const n of KEYED)if(k[n]!==undefined)v[n]=q===1?k[n]:mix(v[n],k[n],q);if(u<k.at)break;from=k.at}
 return v}
/** An SVG path, in stage units, turned into a route a layer can travel. */
export function route(d){const pts=parsePath(d).flat();if(pts.length<2)throw Error('along needs a path with some length');const r=resample(pts,240);
 return p=>{const f=clamp(p)*239,i=Math.min(238,Math.floor(f)),a=r[i],b=r[i+1],q=f-i;return{x:a[0]+(b[0]-a[0])*q,y:a[1]+(b[1]-a[1])*q,angle:Math.atan2(b[1]-a[1],b[0]-a[0])}}}


// Single-stroke display alphabet on a 4x6 grid: "xy" points, "|" lifts the pen.
const G={A:'06 02 10 30 42 46|04 44',B:'06 00 30 41 42 33 03|33 44 45 36 06',C:'41 30 10 01 05 16 36 45',D:'06 00 20 42 44 26 06',E:'40 00 06 46|03 33',F:'40 00 06|03 33',G:'41 30 10 01 05 16 36 45 43 23',H:'00 06|40 46|03 43',I:'10 30|20 26|16 36',J:'40 45 36 16 05',K:'00 06|40 03 46',L:'00 06 46',M:'06 00 23 40 46',N:'06 00 46 40',O:'10 30 41 45 36 16 05 01 10',P:'06 00 30 41 42 33 03',Q:'10 30 41 45 36 16 05 01 10|24 46',R:'06 00 30 41 42 33 03|23 46',S:'41 30 10 01 02 13 33 44 45 36 16 05',T:'00 40|20 26',U:'00 05 16 36 45 40',V:'00 26 40',W:'00 16 23 36 40',X:'00 46|40 06',Y:'00 23 40|23 26',Z:'00 40 06 46',0:'10 30 41 45 36 16 05 01 10',1:'11 20 26|16 36',2:'01 10 30 41 42 06 46',3:'00 40 22 33 44 45 36 16 05',4:'36 30 04 44',5:'40 00 02 32 43 45 36 06',6:'30 12 04 05 16 36 45 44 33 04',7:'00 40 16',8:'10 30 41 42 33 13 02 01 10|13 04 05 16 36 45 44 33',9:'43 13 02 01 10 30 41 42 34 16','!':'20 24|26 26','?':'01 10 30 41 42 23 24|26 26','.':'26 26',',':'26 17','-':'13 33','+':'13 33|22 24',':':'22 22|25 25',"'":'20 21','/':'40 06',' ':''};
// lowercase: x-height from row 2, ascenders to 0, descenders to 8
Object.assign(G,{a:'12 32 43 46|43 34 14 05 16 36 45',b:'00 06|03 12 32 43 45 36 16 05',c:'43 32 12 03 05 16 36 45',d:'40 46|43 32 12 03 05 16 36 45',e:'04 44 43 32 12 03 05 16 36 45',f:'40 30 21 26|12 32',g:'43 32 12 03 04 15 35 44|42 47 38 18 07',h:'00 06|03 12 32 43 46',i:'22 26|20 20',j:'32 37 28 18 07|30 30',k:'00 06|42 04 46',l:'10 20 25 36',m:'02 06|03 12 23 26|23 32 43 46',n:'02 06|03 12 32 43 46',o:'12 32 43 45 36 16 05 03 12',p:'02 08|03 12 32 43 45 36 16 05',q:'42 48|43 32 12 03 05 16 36 45',r:'02 06|04 22 32 43',s:'43 32 12 03 14 34 45 36 16 05',t:'10 15 26 36 45|02 32',u:'02 05 16 36 45|42 46',v:'02 26 42',w:'02 16 24 36 42',x:'02 46|42 06',y:'02 26|42 18 08',z:'02 42 06 46'});
export const supported=Object.keys(G);
function round(c){for(let r=0;r<2&&c.length>2;r++){const o=[c[0]];for(let i=0;i<c.length-1;i++){const a=c[i],b=c[i+1];for(const q of[.22,.78])o.push([lerp(a[0],b[0],q),lerp(a[1],b[1],q)])}o.push(c.at(-1));c=o}return c}
/** Text to stroke contours, centred, fitted into maxWidth. Lowercase is drawn as capitals. */
export function textContours(text,{maxWidth=760,unit=34,tracking=2,leading=9,stretch=1,tall=1,slant=0,sharp=false,lowercase=false}={}){
 const lines=String(text).normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/[\u2018\u2019]/g,"'").split('\n').map(l=>lowercase?l:l.toUpperCase()),adv=4+tracking,wide=Math.max(4,...lines.map(l=>l.length*adv-tracking)),s=Math.min(maxWidth/(wide*stretch+Math.abs(slant)*6*tall),unit),out=[];
 lines.forEach((line,row)=>{const x0=-(line.length*adv-tracking)*s/2,y0=(row-(lines.length-1)/2)*s*leading-3*s;
  [...line].forEach((ch,i)=>{if(G[ch])for(const st of G[ch].split('|')){const p=st.split(' ').map(v=>[x0+(i*adv+ +v[0])*s,y0+ +v[1]*s]);if(p.length===2&&p[0][0]===p[1][0]&&p[0][1]===p[1][1])p[1]=[p[1][0]+.1,p[1][1]];const q=sharp?p:round(p);out.push(q.map(([x,y])=>{const mid=y0+3*s,dy=(y-mid)*tall;return[x*stretch-dy*slant,(y0+3*s)+dy]}))}})});
 return{contours:out,weight:Math.min(s*1.3,40)}}


export const POINTS=72;
function split(cs,n){cs=cs.slice();while(cs.length<n){let j=0;for(let i=1;i<cs.length;i++)if(length(cs[i])>length(cs[j]))j=i;const r=resample(cs[j],POINTS*2);cs.splice(j,1,r.slice(0,POINTS),r.slice(POINTS-1))}return cs.map(c=>resample(c,POINTS))}
/** Match two sets of contours: equal stroke count, then the least-travel direction and start point. */
export function pair(a,b){const n=Math.max(a.length,b.length),A=split(a,n),B=split(b,n);
 return A.map((p,i)=>{const q=B[i],loop=Math.hypot(q[0][0]-q.at(-1)[0],q[0][1]-q.at(-1)[1])<2;let best=q,score=Infinity;
  for(const d of[q,q.slice().reverse()])for(let o=0;o<(loop?POINTS-1:1);o+=3){const r=o?d.slice(o,-1).concat(d.slice(0,o+1)):d;let s=0;for(let k=0;k<POINTS;k+=6)s+=(p[k][0]-r[k][0])**2+(p[k][1]-r[k][1])**2;if(s<score){score=s;best=r}}
  return[p,best]})}
/** p in 0..1. Points leave in sequence and swing on arcs. */
export function morph(pairs,p,{curve='spring',arc=.3,stagger=.45}={}){const f=ease[curve]||ease.spring;
 return pairs.map(([a,b],s)=>a.map((u,k)=>{const lag=(s/pairs.length*.5+k/POINTS*.5)*stagger,q=clamp((p-lag)/(1-stagger)),e=f(q),dx=b[k][0]-u[0],dy=b[k][1]-u[1],bend=Math.sin(TAU/2*q)*(s%2?arc:-arc);
  return[u[0]+dx*e-dy*bend,u[1]+dy*e+dx*bend]}))}


const each=(cs,f)=>cs.map((c,s)=>c.map((p,k)=>f(p[0],p[1],k,s)));
/** (contours, options, time, seed) => contours. Stack them in a layer's `fx` list. */
export const modifiers={
 // hand-drawn line boil, held at a low frame rate like traditional animation
 boil:(cs,{amp=5,fps=10,scale=.09}={},t,seed)=>{const f=Math.floor(t*fps);return each(cs,(x,y,k,s)=>[x+noise(k*scale*3,seed+f*31+s)*amp,y+noise(k*scale*3,seed+f*57+s+9)*amp])},
 // volume-keeping bounce, anchored at the floor
 squish:(cs,{amp=.25,speed=1.2,floor=300}={},t)=>{const k=amp*Math.sin(t*speed*TAU);return each(cs,(x,y)=>[x*(1+k),floor+(y-floor)*(1-k)])},
 bend:(cs,{amount=160,speed=.6,radius=320}={},t)=>{const k=amount*Math.sin(t*speed*TAU);return each(cs,(x,y)=>[x,y+k*((x/radius)**2-.4)])},
 wave:(cs,{amp=18,freq=.018,speed=4}={},t)=>each(cs,(x,y)=>[x,y+Math.sin(x*freq+t*speed)*amp]),
 twist:(cs,{amount=1,radius=420,speed=1.5}={},t)=>each(cs,(x,y)=>{const a=amount*Math.sin(t*speed)*clamp(1-Math.hypot(x,y)/radius);return[x*Math.cos(a)-y*Math.sin(a),x*Math.sin(a)+y*Math.cos(a)]}),
 // horizontal bands jump sideways in bursts
 glitch:(cs,{amp=70,band=42,rate=1.3,chance=.35}={},t,seed)=>{const beat=Math.floor(t*rate*8);if(hash(beat,seed)>chance)return cs;return each(cs,(x,y)=>{const b=Math.floor(y/band);return[x+(hash(b,beat,seed)>.6?(hash(b,beat,seed+1)-.5)*amp*2:0),y]})},
 explode:(cs,{amount=1,distance=380}={},t,seed)=>cs.map((c,s)=>{const a=hash(s,seed)*TAU,d=amount*distance*(.4+hash(s,seed+1));return c.map(([x,y])=>[x+Math.cos(a)*d,y+Math.sin(a)*d])}),
 spin:(cs,{speed=.4}={},t)=>{const c=Math.cos(t*speed),s=Math.sin(t*speed);return each(cs,(x,y)=>[x*c-y*s,x*s+y*c])},
 // draw-on: keep the first `amount` of every stroke
 trim:(cs,{amount=1}={})=>cs.map(c=>{let left=length(c)*clamp(amount);const o=[c[0]];for(let i=1;i<c.length&&left>0;i++){const a=c[i-1],b=c[i],d=Math.hypot(b[0]-a[0],b[1]-a[1]),q=d>left?left/d:1;o.push([a[0]+(b[0]-a[0])*q,a[1]+(b[1]-a[1])*q]);left-=d}return o}),
 pulse:(cs,{bpm=120,amp=.08}={},t)=>{const k=1+amp*Math.exp(-7*((t*bpm/60)%1));return each(cs,(x,y)=>[x*k,y*k])}};


/** Brushes and fills turn contours into plain drawing ops, so canvas and SVG render identically. */
export const brushes={
 solid:(cs,o)=>[{contours:cs,stroke:o.color,width:o.width,alpha:o.alpha}],
 // pressure-sensitive ink: each stroke becomes a filled ribbon with a ragged edge
 ink:(cs,o)=>[{contours:cs.filter(c=>c.length>1).map((c,s)=>{const L=[],R=[],n=c.length-1;for(let i=0;i<=n;i++){const a=c[Math.max(0,i-1)],b=c[Math.min(n,i+1)],dx=b[0]-a[0],dy=b[1]-a[1],d=Math.hypot(dx,dy)||1,w=o.width*.75*(.3+.7*Math.sin(Math.PI*(.06+.88*i/n))**.6)*(1+.35*noise(i*.35,s+o.seed));L.push([c[i][0]-dy/d*w,c[i][1]+dx/d*w]);R.push([c[i][0]+dy/d*w,c[i][1]-dx/d*w])}return L.concat(R.reverse(),[L[0]])}),fill:o.color,alpha:o.alpha,each:true}],
 sketch:(cs,o)=>[0,1,2].map(n=>({contours:cs.map((c,s)=>c.map(([x,y],i)=>[x+noise(i*.17,o.seed+s*7+n*31)*o.width*.7,y+noise(i*.17,o.seed+s*5+n*47)*o.width*.7])),stroke:o.color,width:Math.max(1,o.width*.28),alpha:o.alpha})),
 dots:(cs,o)=>[{contours:cs,stroke:o.color,width:o.width,alpha:o.alpha,dash:[.1,o.width*1.5]}]};
// spans of a polygon set on the horizontal line y (even-odd)
function spans(cs,y){const xs=[];for(const c of cs)for(let i=0,j=c.length-1;i<c.length;j=i++){const a=c[j],b=c[i];if((a[1]>y)!==(b[1]>y))xs.push(a[0]+(y-a[1])/(b[1]-a[1])*(b[0]-a[0]))}return xs.sort((a,b)=>a-b)}
const turn=(cs,a)=>{const c=Math.cos(a),s=Math.sin(a);return cs.map(k=>k.map(([x,y])=>[x*c-y*s,x*s+y*c]))};
const scan=(cs,gap,angle)=>{const r=turn(cs,-angle),[,top,,bot]=bounds(r),rows=[];for(let y=top+gap/2;y<bot&&rows.length<600;y+=gap){const xs=spans(r,y);for(let i=0;i+1<xs.length;i+=2)rows.push([[xs[i],y],[xs[i+1],y]])}return turn(rows,angle)};
export const fills={
 cross:(cs,o)=>{const gap=o.gap||28;return[{contours:[...scan(cs,gap,.79),...scan(cs,gap,-.79)],stroke:o.color,width:gap*.18,alpha:o.alpha}]},
 scribble:(cs,o)=>{const gap=o.gap||20,rows=scan(cs,gap,-.5);return[{contours:[rows.flatMap((r,i)=>i%2?[r[1],r[0]]:r)],stroke:o.color,width:gap*.3,alpha:o.alpha}]},
 // the outline repeated inwards, like a contour map
 echo:(cs,o)=>{const[a,b,c,d]=bounds(cs),x=(a+c)/2,y=(b+d)/2;return[{contours:[.82,.64,.46,.28].flatMap(k=>cs.map(q=>q.map(p=>[x+(p[0]-x)*k,y+(p[1]-y)*k]))),stroke:o.color,width:(o.gap||22)*.28,alpha:o.alpha}]},
 flat:(cs,o)=>[{contours:cs,fill:o.color,alpha:o.alpha}],
 halftone:(cs,o)=>{const[,top,,bot]=bounds(cs),gap=o.gap||24,dots=[];for(let y=top+gap/2,row=0;y<bot;y+=gap*.87,row++){const xs=spans(cs,y),g=clamp((y-top)/(bot-top||1));for(let i=0;i<xs.length;i+=2)for(let x=Math.ceil(xs[i]/gap)*gap+(row%2)*gap/2;x<xs[i+1];x+=gap)dots.push([x,y,gap*(.14+.42*g)])}return[{dots,fill:o.color,alpha:o.alpha}]},
 hatch:(cs,o)=>{const[,top,,bot]=bounds(cs),gap=o.gap||20,lines=[];for(let y=top+gap/2;y<bot;y+=gap){const xs=spans(cs,y);for(let i=0;i+1<xs.length;i+=2)lines.push([[xs[i],y],[xs[i+1],y]])}return[{contours:lines,stroke:o.color,width:gap*.4,alpha:o.alpha}]}};


const rect=(x,y,w,h)=>[[x,y],[x+w,y],[x+w,y+h],[x,y+h],[x,y]];
/** (progress, width, height, seed) => polygons that reveal the incoming scene. */
 export const transitions={
  cut:(p,w,h)=>[rect(0,0,w,h)],
  diagonal:(p,w,h)=>{const d=(w+h)*ease.inOut(p);return[[[0,0],[d,0],[0,d],[0,0]]]},
  blinds:(p,w,h)=>Array.from({length:10},(_,i)=>rect(0,h*i/10,w,(h/10+1)*ease.snap(p))),
  checker:(p,w,h,seed)=>{const s=w/6,out=[];for(let j=0;j*s<h;j++)for(let i=0;i<6;i++){const q=Math.min(1,Math.max(0,p*2-hash(i,j,seed)));if(q)out.push(rect(i*s+s*(1-q)/2,j*s+s*(1-q)/2,s*q+1,s*q+1))}return out},
  flood:(p,w,h)=>{const e=ease.inOut(p),R=Math.hypot(w,h)*.75*e;return[Array.from({length:121},(_,i)=>{const a=i/120*TAU,r=R*(1+.2*(1-e)*Math.sin(a*6));return[w/2+Math.cos(a+e*3)*r,h/2+Math.sin(a+e*3)*r]})]},
  tear:(p,w,h,seed)=>{const x=lerp(-90,w+90,ease.snap(p)),edge=Array.from({length:41},(_,i)=>[x+(hash(i,seed)-.5)*110,h*i/40]);return[[[-20,0],...edge,[-20,h],[-20,0]]]},
  slices:(p,w,h,seed)=>Array.from({length:9},(_,i)=>{const q=ease.snap(Math.min(1,Math.max(0,p*1.6-hash(i,seed)*.6))),from=i%2?w:0;return rect(i%2?from-w*q:0,h*i/9,w*q,h/9+1)}),
  shutter:(p,w,h)=>Array.from({length:7},(_,i)=>rect(w*i/7,0,(w/7+1)*ease.inOut(p),h))};
 transitions.flow=transitions.flood;transitions.fade=transitions.cut;transitions.slide=transitions.diagonal;transitions.wipe=transitions.shutter;
 fills.solid=fills.flat;brushes.line=brushes.solid;brushes.pen=brushes.ink;


/** Load a picture into an asset: {width,height,data,source}. Use it with createPlayer(el, doc, {assets:{photo}}). */
export async function loadImage(url,max=480){const img=new Image();if(!/^(data|blob):/.test(url))img.crossOrigin='anonymous';img.src=url;
 try{await img.decode()}catch{throw Error('could not load image: '+url.slice(0,80))}
 const k=Math.min(1,max/Math.max(img.width,img.height)),c=document.createElement('canvas');c.width=Math.round(img.width*k);c.height=Math.round(img.height*k);
 const x=c.getContext('2d');x.drawImage(img,0,0,c.width,c.height);return{width:c.width,height:c.height,data:x.getImageData(0,0,c.width,c.height).data,source:c}}
// darkness 0..1, stretched to the photo's own darkest and lightest
const seen=new WeakMap();
function levels(a){let r=seen.get(a);if(!r){let lo=255,hi=0;for(let i=0;i<a.data.length;i+=4){const l=a.data[i]*.3+a.data[i+1]*.59+a.data[i+2]*.11;lo=Math.min(lo,l);hi=Math.max(hi,l)}seen.set(a,r=[lo,Math.max(hi-lo,1)])}return r}
const dark=(a,u,v)=>{const[lo,range]=levels(a);const i=(Math.floor(clamp(v,0,.999)*a.height)*a.width+Math.floor(clamp(u,0,.999)*a.width))*4;return 1-clamp((a.data[i]*.3+a.data[i+1]*.59+a.data[i+2]*.11-lo)/range)};
/** style 'warp' bends the photo itself, 'lines' and 'halftone' redraw it as vectors. */
export function imageSource(a,{style='warp',size=600,rows=48,cells=9,amp=1}={}){const w=size,h=size*a.height/a.width;
 // engraving: each line is a ribbon that thickens where the photo is dark
 if(style==='lines'){const gap=h/rows,n=110;return{kind:'ribbon',contours:Array.from({length:rows},(_,j)=>{const top=[],low=[],y=((j+.5)/rows-.5)*h;for(let i=0;i<n;i++){const u=i/(n-1),t=gap*(.04+.5*dark(a,u,(j+.5)/rows)**1.3*amp);top.push([(u-.5)*w,y-t]);low.push([(u-.5)*w,y+t])}return top.concat(low.reverse(),[top[0]])})}}
 if(style==='halftone'){const gap=w/rows,pts=[],r=[];for(let j=0,y=gap/2;y<h;j++,y+=gap*.87)for(let x=(j%2)*gap/2+gap/4;x<w;x+=gap){pts.push([x-w/2,y-h/2]);r.push(gap*.62*Math.sqrt(dark(a,x/w,y/h))*amp)}return{kind:'dots',contours:[pts],radii:r}}
 return{kind:'warp',asset:a,contours:Array.from({length:cells+1},(_,j)=>Array.from({length:cells+1},(_,i)=>[(i/cells-.5)*w,(j/cells-.5)*h]))}}



const KEYS='id text shape path image style x y scale rotate color width opacity brush stroke fill misprint enter delay morph curve arc stagger fx drawTime size rows cells amp unit maxWidth tracking leading petals points inner seed wobble count length gap m n1 n2 n3 keys exit exitTime along alongTime orient arms solid turn spin3d depth shade ink lowercase stretch tall slant sharp'.split(' ');
const LIMITS={width:[0,400],opacity:[0,1],delay:[0,3600],morph:[.01,60],stagger:[0,.95],size:[1,4000],rows:[2,120],cells:[1,30],count:[1,200],points:[2,200],petals:[1,60],unit:[1,400],gap:[4,1000],m:[0,40],n1:[.1,100],n2:[.1,100],n3:[.1,100],arms:[2,12],stretch:[.3,3],depth:[0,200],exitTime:[.05,60],alongTime:[.05,600],tall:[.3,4],slant:[-1,1]};
const NUMBERS=['x','y','scale','rotate','arc','maxWidth','amp','inner','seed','wobble','length','tracking','leading',...Object.keys(LIMITS)];
const obj=v=>v!==null&&typeof v==='object'&&!Array.isArray(v),has=(o,k)=>Object.hasOwn(o,k);
// one insertion, deletion or swap away
const near=(a,b)=>{if(Math.abs(a.length-b.length)>1||a.length<3)return false;let i=0;while(a[i]===b[i]&&i<a.length)i++;return a.slice(i+1)===b.slice(i+1)||a.slice(i+1)===b.slice(i)||a.slice(i)===b.slice(i+1)};
/** Returns readable problems, never throws. An empty list means compile() will accept the document. */
export function validate(doc){const e=[];
 if(!obj(doc)||!Array.isArray(doc.scenes)||!doc.scenes.length)return['scenes must be a non-empty array'];
 if(doc.size!==undefined&&!(Array.isArray(doc.size)&&doc.size.every(v=>v>0&&v<=8192)&&doc.size.length===2))e.push('size must be [width, height], each up to 8192');
 doc.scenes.forEach((s,i)=>{const at=`scenes[${i}]`;if(!obj(s))return e.push(`${at} must be an object`);
  if(!(s.duration>0&&s.duration<=3600))e.push(`${at}.duration must be a number from 0 to 3600 seconds`);
  if(s.transition!==undefined&&!has(transitions,s.transition))e.push(`${at}.transition unknown: ${s.transition}`);
  if(s.layers!==undefined&&!Array.isArray(s.layers))return e.push(`${at}.layers must be an array`);
  const ids=new Set();(s.layers||[]).forEach((l,j)=>{const p=`${at}.layers[${j}]`;if(!obj(l))return e.push(`${p} must be an object`);
   if(['text','shape','path','image','solid'].filter(k=>l[k]!=null).length!==1)e.push(`${p} needs exactly one of text, shape, path, image, solid`);
   for(const k in l){if(KEYS.includes(k))continue;const hit=k==='colour'?'color':KEYS.find(v=>near(k,v));if(hit)e.push(`${p}.${k}: did you mean "${hit}"?`)}
   for(const k of NUMBERS){const v=l[k];if(v===undefined)continue;const[a,b]=LIMITS[k]||[-1e6,1e6];if(!(typeof v==='number'&&v>=a&&v<=b))e.push(`${p}.${k} must be a number from ${a} to ${b}`)}
   for(const[k,set]of[['shape',shapes],['solid',solids],['brush',brushes],['curve',ease]])if(l[k]!=null&&!has(set,l[k]))e.push(`${p}.${k} unknown: ${l[k]}`);
   if(l.enter!==undefined&&!['draw','slam','burst','none'].includes(l.enter))e.push(`${p}.enter unknown: ${l.enter}`);
   if(l.style!==undefined&&!['warp','lines','halftone','cel','wire','dots'].includes(l.style))e.push(`${p}.style unknown: ${l.style}`);
   if(l.fill?.type&&!has(fills,l.fill.type))e.push(`${p}.fill.type unknown: ${l.fill.type}`);
   if(l.fill?.gap!==undefined&&!(l.fill.gap>=4))e.push(`${p}.fill.gap must be 4 or more`);
   if(l.exit!==undefined&&!['fade','shrink','drop','undraw','none'].includes(l.exit))e.push(`${p}.exit unknown: ${l.exit}`);
   if(l.along!==undefined&&(typeof l.along!=='string'||!/\d[^\d]+\d[^\d]+\d/.test(l.along)))e.push(`${p}.along must be SVG path data`);
   if(l.keys!==undefined){if(!Array.isArray(l.keys))e.push(`${p}.keys must be a list`);else{let last=0;l.keys.forEach((k,n)=>{const w=`${p}.keys[${n}]`;if(!obj(k)||!(k.at>=last))return e.push(`${w}.at must be a time, in order`);last=k.at;
     for(const f in k){if(f==='at')continue;if(f==='ease'){if(!has(ease,k[f]))e.push(`${w}.ease unknown: ${k[f]}`)}else if(!['x','y','scale','rotate','opacity','color','width'].includes(f))e.push(`${w}.${f} cannot be keyframed`);else if(f!=='color'&&!Number.isFinite(k[f]))e.push(`${w}.${f} must be a number`)}})}}
   for(const k of['turn','spin3d'])if(l[k]!==undefined&&!(Array.isArray(l[k])&&l[k].length===2&&l[k].every(Number.isFinite)))e.push(`${p}.${k} must be [around x, around y]`);
   if(l.misprint!==undefined&&!(Array.isArray(l.misprint)&&l.misprint.length<=4))e.push(`${p}.misprint must be up to 4 colours`);
   if(l.fx!==undefined&&!(Array.isArray(l.fx)&&l.fx.every(f=>Array.isArray(f))))e.push(`${p}.fx must be a list of [name, options]`);
   else for(const f of l.fx||[])if(!has(modifiers,f[0]))e.push(`${p}.fx unknown: ${f[0]}`);
   if(l.id!=null){if(ids.has(l.id))e.push(`${p}.id repeated: ${l.id}`);ids.add(l.id)}})});
 return e}









function source(l,assets){
 if(l.solid!=null)return{kind:'solid',verts:solids[l.solid](),contours:[],weight:14};
 if(l.image!=null){if(!assets[l.image])throw Error('missing asset: '+l.image);return imageSource(assets[l.image],l)}
 if(l.text!=null){const t=textContours(l.text,l);return{contours:t.contours,weight:t.weight}}
 if(l.path!=null){const cs=parsePath(l.path),[a,b,c,d]=bounds(cs),k=600/Math.max(c-a,d-b,1);return{contours:cs.map(q=>q.map(([x,y])=>[(x-(a+c)/2)*k,(y-(b+d)/2)*k])),weight:14}}
 return{contours:shapes[l.shape](l),weight:16}}
const place=(cs,{x,y,scale,rotate})=>{const c=Math.cos(rotate),s=Math.sin(rotate);return cs.map(k=>k.map(([a,b])=>[x+(a*c-b*s)*scale,y+(a*s+b*c)*scale]))};
/** Compile once, then frame(t) returns a display list. Pure: no DOM, no clock, same t gives same picture. */
export function compile(doc,{assets={}}={}){const errors=validate(doc);if(errors.length)throw Error(errors.join('; '));
 const[W,H]=doc.size||[1080,1920],seed=doc.seed??7;let at=0;
 const scenes=doc.scenes.map(s=>{const out={...s,at,layers:(s.layers||[]).map((l,i)=>({x:W/2,y:H/2,scale:1,rotate:0,color:'#ffffff',...l,key:l.id??'#'+i,src:source(l,assets),route:l.along?route(l.along):null}))};at+=s.duration;return out}),total=at;
 // keyframes, then the travel path on top
 function pose(l,u){const v=keyframes(l,l.keys,u);if(!l.route)return v;
  const start=l.delay||0,len=l.alongTime??2,p=l.route(ease.inOut(clamp((u-start)/len)));if(l.orient)v.rotate+=p.angle;
  // on the path until it ends; after that, later x/y keys take over from the path's end
  const after=u>start+len?keyframes({x:p.x,y:p.y},(l.keys||[]).filter(k=>k.at>start+len),u,start+len):p;v.x=after.x;v.y=after.y;return v}
 // where each layer finishes its scene, so the next morph starts from there
 for(const s of scenes)for(const l of s.layers)l.end={...l,...pose(l,s.duration)};
 scenes.forEach((s,i)=>{const prev=scenes[i-1];for(const l of s.layers){const from=l.id!=null&&prev?.layers.find(p=>p.id===l.id);if(from&&from.src.kind==='solid'&&l.src.kind==='solid')l.from=from;
  else if(from&&!from.src.kind&&!l.src.kind&&from.src.contours.length&&l.src.contours.length){l.from=from;l.pairs=pair(from.src.contours,l.src.contours)}}});
 // seamless: the first scene morphs out of the last one when the piece loops
 const wrap=new Map();if(doc.seamless&&scenes.length>1)for(const l of scenes[0].layers){const from=scenes.at(-1).layers.find(p=>p.id!=null&&p.id===l.id);if(from&&from.src.kind==='solid'&&l.src.kind==='solid')wrap.set(l,{...l,from});else if(from&&!from.src.kind&&!l.src.kind&&from.src.contours.length&&l.src.contours.length)wrap.set(l,{...l,from,pairs:pair(from.src.contours,l.src.contours)})}
 let ground='#000000';
 function layer(l,u,t,i,length){
  const posed=pose(l,u),leave=l.exit&&l.exit!=='none'?clamp((u-(length-(l.exitTime??.5)))/(l.exitTime??.5)):0;const enter=l.enter??'draw',dur=l.morph??.9,p=clamp((u-(l.delay||0))/dur);
  if(u<(l.delay||0)&&!l.from)return[];
  let cs=l.src.contours,width=l.width??l.src.weight,v={x:posed.x,y:posed.y,scale:posed.scale,rotate:posed.rotate},color=posed.color;
  width=posed.width??width;let opacity=posed.opacity??1;
  if(l.from){const f=l.from.end,e=ease.inOut(p);if(l.pairs)cs=p<1?morph(l.pairs,p,l):l.src.contours;for(const k in v)v[k]=lerp(f[k],v[k],e);opacity=lerp(f.opacity??1,opacity,e);color=mix(f.color,color,e);width=lerp(f.width??f.src.weight,width,e)}
  else if(enter==='draw')cs=modifiers.trim(cs,{amount:ease.inOut(p)});
  else if(enter==='slam'){const e=ease.spring(p);v.scale*=lerp(3.2,1,e);v.rotate+=(1-e)*.4}
  else if(enter==='burst')cs=modifiers.explode(cs,{amount:1-ease.spring(p)},u,seed+i);
  if(leave){const e=ease.in(leave);if(l.exit==='fade')opacity*=1-e;else if(l.exit==='shrink')v.scale*=1-e;else if(l.exit==='drop')v.y+=e*H;else if(!l.src.kind){cs=modifiers.trim(cs,{amount:1-e});opacity*=1-e*e}}
  const rx=(l.turn?.[0]||0)+(l.spin3d?.[0]||0)*t,ry=(l.turn?.[1]||0)+(l.spin3d?.[1]||0)*t;
  if(l.src.kind==='solid'){let verts=l.src.verts;const from=l.from?.src.kind==='solid'?l.from.src.verts:null;
   if(from&&p<1){const e=ease.inOut(p);verts=verts.map((q,n)=>[lerp(from[n][0],q[0],e),lerp(from[n][1],q[1],e),lerp(from[n][2],q[2],e)])}
   const grow=from||enter==='none'?1:ease.spring(p),pts=verts.map(q=>project(q,rx,ry));let flat=[pts.map(q=>[q[0]*grow,q[1]*grow])];
   for(const[name,opt]of l.fx||[])if(name!=='trim')flat=modifiers[name](flat,opt,t,seed+i);
   return shadeSolid(pts,place(flat,v)[0],{style:l.style,color,shade:l.shade||mix(color,ground,.75),ink:l.ink,alpha:opacity,width,scale:v.scale})}
  if(l.turn||l.spin3d)cs=cs.map(c=>c.map(q=>project([q[0],q[1],0],rx,ry)));
  if(l.src.kind){let k=l.src.contours;for(const[name,opt]of l.fx||[])if(name!=='trim')k=modifiers[name](k,opt,t,seed+i);k=place(k,v);const alpha=opacity*(enter==='none'?1:ease.out(p));
   if(l.src.kind==='ribbon')return[{contours:k,fill:color,alpha,each:true}];
   return[l.src.kind==='warp'?{image:l.src.asset,grid:k,alpha}:{dots:k[0].map((q,n)=>[q[0],q[1],l.src.radii[n]*v.scale]),fill:color,alpha}]}
  const finish=k=>{for(const[name,opt]of l.fx||[])k=modifiers[name](k,opt,t,seed+i);return place(k,v)};
  // fills always use the whole target outline, never the split morph strokes
  const whole=l.fill&&l.from&&p<1?finish(l.src.contours):null;cs=finish(cs);const ops=[],o={color,width:width*v.scale,alpha:opacity,seed:seed+i};
  if(l.fill){const f=typeof l.fill==='string'?{color:l.fill}:l.fill,a=o.alpha*(l.from?ease.in(p):enter==='draw'?ease.in(p):1);
   ops.push(...fills[f.type||'flat'](whole||cs,{color,...f,alpha:a}))}
  if(l.stroke!==false){const draw=brushes[l.brush||'solid'];
   // misregistered print: the same stroke again, shifted, in other inks
   (l.misprint||[]).forEach((c,n)=>{const d=(n+1)*(9+4*Math.sin(t*9+n*2));ops.push(...draw(cs.map(k=>k.map(([x,y])=>[x+(n%2?-d:d),y+d*.6])),{...o,color:c}))});
   // depth: the same stroke stepped back into the page, darkest first
   if(l.depth){const side=l.shade||mix(color,ground,.55),steps=Math.min(14,Math.ceil(l.depth/Math.max(4,o.width/v.scale*.25))),ax=Math.sin(ry)||.55,ay=-Math.sin(rx)||.83;
    for(let n=steps;n>0;n--){const d=l.depth*n/steps*v.scale;ops.push(...draw(cs.map(k=>k.map(q=>[q[0]+ax*d,q[1]+ay*d])),{...o,color:mix(side,ground,n/steps*.5)}))}}
   ops.push(...draw(cs,o))}
  return ops}
 function paint(s,u,t){ground=s.bg||'#000000';return{bg:s.bg||'#000000',ops:s.layers.flatMap((l,i)=>layer(looped&&wrap.get(l)||l,u,t,i,s.duration))}}
 let looped=false;
 function frame(time){const t=((time%total)+total)%total;looped=time>=total;let i=scenes.length-1;while(scenes[i].at>t)i--;
  const s=scenes[i],u=t-s.at,kind=s.transition||'cut',len=Math.min(s.transitionTime??.55,s.duration),groups=[];
  if(kind!=='cut'&&u<len&&i>0){const prev=scenes[i-1];groups.push(paint(prev,prev.duration,t),{...paint(s,u,t),clip:transitions[kind](u/len,W,H,seed+i)})}
  else groups.push(paint(s,u,t));
  return{width:W,height:H,time:t,scene:i,groups}}
 return{width:W,height:H,duration:total,starts:scenes.map(s=>s.at),frame}}


const trace=(x,cs)=>{for(const c of cs){if(!c.length)continue;x.moveTo(c[0][0],c[0][1]);for(let i=1;i<c.length;i++)x.lineTo(c[i][0],c[i][1])}};
// draw one textured triangle: s = photo pixels, d = where they land
function tri(x,img,s,d){const[[a,b],[c,e],[f,g]]=s,[[h,i],[j,k],[l,m]]=d,det=(c-a)*(g-b)-(f-a)*(e-b),
 A=((j-h)*(g-b)-(l-h)*(e-b))/det,B=((k-i)*(g-b)-(m-i)*(e-b))/det,C=((l-h)*(c-a)-(j-h)*(f-a))/det,D=((m-i)*(c-a)-(k-i)*(f-a))/det,
 mx=(h+j+l)/3,my=(i+k+m)/3;x.save();x.beginPath();for(const[p,q]of d){const n=Math.hypot(p-mx,q-my)||1;x.lineTo(p+(p-mx)/n*1.5,q+(q-my)/n*1.5)}x.clip();
 x.transform(A,B,C,D,h-A*a-C*b,i-B*a-D*b);const x0=Math.max(0,Math.min(a,c,f)-1),y0=Math.max(0,Math.min(b,e,g)-1),sw=Math.min(img.width,Math.max(a,c,f)+1)-x0,sh=Math.min(img.height,Math.max(b,e,g)+1)-y0;x.drawImage(img,x0,y0,sw,sh,x0,y0,sw,sh);x.restore()}
function warp(x,{image,grid}){if(warpGL(x,image.source,grid))return;const n=grid.length-1,m=grid[0].length-1,w=image.width/m,h=image.height/n;
 for(let j=0;j<n;j++)for(let i=0;i<m;i++){const s=[[i*w,j*h],[(i+1)*w,j*h],[(i+1)*w,(j+1)*h],[i*w,(j+1)*h]],d=[grid[j][i],grid[j][i+1],grid[j+1][i+1],grid[j+1][i]];
  tri(x,image.source,[s[0],s[1],s[2]],[d[0],d[1],d[2]]);tri(x,image.source,[s[0],s[2],s[3]],[d[0],d[2],d[3]])}}
export function drawCanvas(x,f){x.lineCap=x.lineJoin='round';
 for(const g of f.groups){x.save();if(g.clip){x.beginPath();trace(x,g.clip);x.clip()}x.fillStyle=g.bg;x.fillRect(0,0,f.width,f.height);
  for(const o of g.ops){x.globalAlpha=o.alpha??1;if(o.image){warp(x,o);continue}
   // dots of like size are drawn together as round-capped points, far faster than thousands of arcs
   if(o.dots){const sizes=new Map();for(const q of o.dots){const k=Math.round(q[2]*1.5);if(k>0)(sizes.get(k)||sizes.set(k,[]).get(k)).push(q)}
    x.strokeStyle=o.fill;for(const[k,list]of sizes){x.lineWidth=k/.75;x.beginPath();for(const[a,b]of list){x.moveTo(a,b);x.lineTo(a+.01,b)}x.stroke()}continue}
   if(o.each){x.fillStyle=o.fill;if(o.stroke){x.strokeStyle=o.stroke;x.lineWidth=o.width}for(const c of o.contours){x.beginPath();trace(x,[c]);x.fill()}if(o.stroke){x.beginPath();trace(x,o.contours);x.stroke()}continue}
   x.beginPath();
   trace(x,o.contours);
   if(o.fill){x.fillStyle=o.fill;x.fill('evenodd')}
   if(o.stroke){x.strokeStyle=o.stroke;x.lineWidth=o.width;x.setLineDash(o.dash||[]);x.stroke();x.setLineDash([])}}
  x.restore()}}
const d=cs=>cs.filter(c=>c.length).map(c=>'M'+c.map(p=>p[0].toFixed(1)+' '+p[1].toFixed(1)).join('L')).join('');
const attr=v=>String(v).replace(/[&<>"]/g,c=>`&#${c.charCodeAt(0)};`);
/** One frame as a standalone, resolution-free SVG string. */
export function toSVG(f){let defs='',body='';f.groups.forEach((g,i)=>{let inner=`<rect width="${f.width}" height="${f.height}" fill="${attr(g.bg)}"/>`;
  for(const o of g.ops){const a=`opacity="${(o.alpha??1).toFixed(3)}"`;
   if(o.image)continue;
   if(o.dots)inner+=`<g fill="${attr(o.fill)}" ${a}>${o.dots.map(([x,y,r])=>`<circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="${r.toFixed(1)}"/>`).join('')}</g>`;
   else inner+=`<path d="${d(o.contours)}" ${a} fill="${o.fill?attr(o.fill):'none'}" fill-rule="${o.each?'nonzero':'evenodd'}"${o.stroke?` stroke="${attr(o.stroke)}" stroke-width="${o.width.toFixed(1)}" stroke-linecap="round" stroke-linejoin="round"${o.dash?` stroke-dasharray="${o.dash.join(' ')}"`:''}`:''}/>`}
  if(g.clip){defs+=`<clipPath id="m${i}"><path d="${d(g.clip)}"/></clipPath>`;body+=`<g clip-path="url(#m${i})">${inner}</g>`}else body+=inner});
 return`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${f.width} ${f.height}"><defs>${defs}</defs>${body}</svg>`}


/** Bends a frame around a point. mode: push, pinch or swirl. amount may overshoot below zero for a jelly rebound. */
export function deform(frame,[px,py],{mode='push',radius=220,strength=110,amount=1}={}){
 if(!amount)return frame;
 const move=p=>{const dx=p[0]-px,dy=p[1]-py,d=Math.hypot(dx,dy);if(d>=radius)return p;const f=(1-d/radius)**2*amount,out=p.slice();
  if(mode==='swirl'){const a=f*strength/40,c=Math.cos(a),s=Math.sin(a);out[0]=px+dx*c-dy*s;out[1]=py+dx*s+dy*c}
  else{const k=(mode==='pinch'?-clamp(d/strength):1)*strength*f/(d||1);out[0]+=dx*k;out[1]+=dy*k}return out};
 const all=cs=>cs.map(c=>c.map(move));
 return{...frame,groups:frame.groups.map(g=>({...g,ops:g.ops.map(o=>o.dots?{...o,dots:o.dots.map(move)}:o.grid?{...o,grid:all(o.grid)}:{...o,contours:all(o.contours)})}))}}

// Bends a photo on the graphics chip. Returns false where WebGL is missing, so the caller can draw it the slow way.
let gpu;
function setup(){const canvas=document.createElement('canvas'),gl=canvas.getContext('webgl',{antialias:true});if(!gl)return null;
 const program=gl.createProgram();for(const[type,src]of[[gl.VERTEX_SHADER,'attribute vec2 p,t;varying vec2 v;void main(){v=t;gl_Position=vec4(p,0,1);}'],[gl.FRAGMENT_SHADER,'precision mediump float;uniform sampler2D s;varying vec2 v;void main(){gl_FragColor=texture2D(s,v);}']]){const sh=gl.createShader(type);gl.shaderSource(sh,src);gl.compileShader(sh);gl.attachShader(program,sh)}
 gl.linkProgram(program);if(!gl.getProgramParameter(program,gl.LINK_STATUS))return null;gl.useProgram(program);
 gl.bindBuffer(gl.ARRAY_BUFFER,gl.createBuffer());for(const[n,at]of[['p',0],['t',8]]){const a=gl.getAttribLocation(program,n);gl.enableVertexAttribArray(a);gl.vertexAttribPointer(a,2,gl.FLOAT,false,16,at)}
 const made={canvas,gl,textures:new WeakMap()};
 // a phone may take the context back at any time; start again on the next frame
 canvas.addEventListener('webglcontextlost',()=>{if(gpu===made)gpu=undefined});return made}
export function warpGL(x,image,grid){
 try{if(gpu===undefined)gpu=setup();if(!gpu)return false;const{canvas,gl,textures}=gpu;if(gl.isContextLost())return false;
  const W=x.canvas.width,H=x.canvas.height;if(canvas.width!==W||canvas.height!==H){canvas.width=W;canvas.height=H}
  let tex=textures.get(image);if(!tex){tex=gl.createTexture();gl.bindTexture(gl.TEXTURE_2D,tex);gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,image);
   for(const[k,v]of[[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE],[gl.TEXTURE_MIN_FILTER,gl.LINEAR]])gl.texParameteri(gl.TEXTURE_2D,k,v);textures.set(image,tex)}else gl.bindTexture(gl.TEXTURE_2D,tex);
  const M=x.getTransform(),n=grid.length-1,m=grid[0].length-1,data=[];
  const vert=(i,j)=>{const[px,py]=grid[j][i];data.push((M.a*px+M.c*py+M.e)/W*2-1,1-(M.b*px+M.d*py+M.f)/H*2,i/m,j/n)};
  for(let j=0;j<n;j++)for(let i=0;i<m;i++){vert(i,j);vert(i+1,j);vert(i+1,j+1);vert(i,j);vert(i+1,j+1);vert(i,j+1)}
  gl.viewport(0,0,W,H);gl.clearColor(0,0,0,0);gl.clear(gl.COLOR_BUFFER_BIT);gl.bufferData(gl.ARRAY_BUFFER,new Float32Array(data),gl.STREAM_DRAW);gl.drawArrays(gl.TRIANGLES,0,data.length/4);
  x.save();x.setTransform(1,0,0,1,0,0);x.drawImage(canvas,0,0);x.restore();return true}
 catch{return false}}



/** Plays a document inside `el`. Throws on a bad document before touching the page. */
export function createPlayer(el,doc,{autoplay=true,loop=true,onScene,onEnd,onError,assets,touch=false}={}){
 if(typeof el==='string'&&typeof document!=='undefined')el=document.querySelector(el)||document.getElementById(el);
 if(!el?.append&&typeof document!=='undefined')el=document.getElementById('stage')||document.getElementById('app')||document.body;
 if(!el?.append)throw Error('createPlayer needs an element');
 let movie=compile(doc,{assets}),t=0,laps=0,raf=0,last=0,scene=-1,playing=false,seen=true,dead=false,recording=null;
 const cv=document.createElement('canvas'),x=cv.getContext('2d');el.append(cv);
 const still=globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
 let quality=1,cost=0,frames=0;
 function draw(){if(dead)return;const began=performance.now();try{const f=movie.frame(t+(loop&&laps?movie.duration:0));x.setTransform(cv.width/movie.width,0,0,cv.height/movie.height,0,0);drawCanvas(x,at?deform(f,at,{...(typeof touch==='string'?{mode:touch}:touch),amount}):f);if(f.scene!==scene)onScene?.(scene=f.scene);
   cost+=performance.now()-began;if(++frames===45){if(playing&&!recording&&cost/frames>20&&quality>.5){quality*=.8;queueMicrotask(size)}cost=frames=0}}
  catch(e){playing=false;halt();if(onError)onError(e);else console.error(e)}}
 function size(){if(dead)return;cv.style.cssText=`${touch?'touch-action:pan-y;':''}display:block;width:100%;aspect-ratio:${movie.width}/${movie.height}`;
  // at most about 2 megapixels, so large screens stay smooth
  const want=(el.clientWidth||360)*Math.min(globalThis.devicePixelRatio||1,2)*quality,w=Math.round(Math.min(want,Math.sqrt(2e6*movie.width/movie.height)));
  if(cv.width!==w){cv.width=w;cv.height=Math.round(w*movie.height/movie.width)}else cv.height=Math.round(w*movie.height/movie.width);draw()}
 let at=null,held=false,amount=0,speed=0;
 const run=()=>{if(!raf&&(playing||at)&&seen&&!dead)raf=requestAnimationFrame(tick)};
 function halt(){cancelAnimationFrame(raf);raf=0;last=0}
 function tick(now){raf=0;const dt=last?Math.min((now-last)/1000,.05):0;last=now;if(playing)t+=dt;
  // a loose spring: follows the finger, then wobbles back
  if(at){speed+=(((held?1:0)-amount)*220-speed*9)*dt;amount+=speed*dt;if(!held&&Math.abs(amount)<.004&&Math.abs(speed)<.05){at=null;amount=speed=0}}
  if(playing&&t>=movie.duration){if(loop){t%=movie.duration;laps++}else{t=movie.duration-.001;playing=false}onEnd?.()}draw();run()}
 if(touch){const down=e=>{const r=cv.getBoundingClientRect();at=[(e.clientX-r.left)/r.width*movie.width,(e.clientY-r.top)/r.height*movie.height];held=true;run()},up=()=>{held=false};
  cv.addEventListener('pointerdown',down);cv.addEventListener('pointermove',e=>held&&down(e));for(const n of['pointerup','pointercancel','pointerleave'])cv.addEventListener(n,up)}
 const api={canvas:cv,
  load(next){const m=compile(next,{assets});movie=m;t=0;laps=0;scene=-1;size();run();return api},
  play(){if(dead)return api;if(!loop&&t>=movie.duration-.001)t=0;playing=true;run();return api},
  pause(){playing=false;if(!at)halt();return api},
  seek(s){t=Math.max(0,Math.min(Number(s)||0,movie.duration-.001));laps=0;draw();return api},
  next(){return api.seek(movie.starts.find(s=>s>t+.01)??0)},
  get time(){return t},get duration(){return movie.duration},get playing(){return playing},get quality(){return quality},
  svg:()=>toSVG(movie.frame(t)),
  record(seconds=movie.duration,fps=60){
   if(dead||recording)return Promise.reject(Error(dead?'player was destroyed':'already recording'));
   if(!globalThis.MediaRecorder||!cv.captureStream)return Promise.reject(Error('video recording is not supported here'));
   const type=['video/mp4;codecs=avc1','video/webm;codecs=vp9','video/webm'].find(m=>MediaRecorder.isTypeSupported(m)),stream=cv.captureStream(fps),parts=[],was=playing;
   return new Promise((res,rej)=>{const done=()=>{stream.getTracks().forEach(s=>s.stop());recording=null;if(!was)api.pause()};
    try{const rec=new MediaRecorder(stream,{mimeType:type,videoBitsPerSecond:1e7});recording=rec;
     rec.ondataavailable=e=>parts.push(e.data);rec.onerror=e=>{done();rej(e.error)};rec.onstop=()=>{done();res(new Blob(parts,{type:rec.mimeType}))};
     api.seek(0);api.play();rec.start();setTimeout(()=>rec.state!=='inactive'&&rec.stop(),seconds*1000)}catch(e){done();rej(e)}})},
  destroy(){if(dead)return;if(recording?.state==='recording')recording.stop();dead=true;halt();ro?.disconnect();io?.disconnect();cv.remove()}};
 const ro=globalThis.ResizeObserver&&new ResizeObserver(size);ro?.observe(el);
 const io=globalThis.IntersectionObserver&&new IntersectionObserver(([e])=>{seen=e.isIntersecting;seen?run():halt()});io?.observe(cv);
 size();if(autoplay&&!still)api.play();else api.seek(Math.min(1.5,movie.duration/2));if(typeof window!=='undefined'){window.__aioMusePlayers=window.__aioMusePlayers||[];window.__aioMusePlayers.push(api);window.__aioMusePlayer=api;try{window.dispatchEvent(new CustomEvent('aio:muse-ready',{detail:api}))}catch(_){}}return api}

const INK='#0a0a0a',PAPER='#e9e4d6',RED='#ff3b2f',BLUE='#2a2df5';
const boil=['boil',{amp:4}];
/** A finished title piece that exercises every module. Copy it and change the words. */
export function riot(a='make',b='it\nloud',c='muse'){return{size:[1080,1920],seed:11,scenes:[
 {duration:2,bg:PAPER,layers:[{id:'a',shape:'eye',y:860,scale:1.25,color:INK,brush:'ink',width:22,misprint:[RED,BLUE],fx:[boil]},{text:a,y:1480,color:INK,enter:'slam',delay:.5,fx:[boil]}]},
 {duration:2,bg:RED,transition:'tear',layers:[{id:'a',text:b,y:900,unit:60,maxWidth:880,color:INK,misprint:[PAPER],fx:[boil,['glitch',{}]]}]},
 {duration:2,bg:INK,transition:'slices',layers:[{shape:'spike',scale:1.6,color:BLUE,stroke:false,fill:{type:'halftone',color:BLUE,gap:30},fx:[['spin',{}]],enter:'slam'},{id:'a',shape:'bolt',scale:1.5,color:RED,fill:RED,misprint:[PAPER],fx:[boil,['pulse',{}]]}]},
 {duration:2,bg:BLUE,transition:'shutter',layers:[{id:'a',shape:'heart',scale:1.3,color:PAPER,brush:'ink',width:20,fill:{type:'hatch',color:RED,gap:30},fx:[boil,['twist',{}]]}]},
 {duration:2.6,bg:PAPER,transition:'flood',layers:[{shape:'circle',scale:1.45,color:RED,brush:'dots',width:20,fx:[['spin',{}]]},{id:'a',text:c,unit:52,maxWidth:760,color:INK,brush:'ink',width:30,misprint:[RED,BLUE],fx:[boil]}]}]}}


/** Swatches: [background, back shape, front fill, outline] */
export const swatches={paper:['#e9e4d6','#ff3b2f','#2a2df5','#0a0a0a'],night:['#0a0a0a','#2a2df5','#ff3b2f','#e9e4d6'],siren:['#ff3b2f','#0a0a0a','#e9e4d6','#0a0a0a'],
 ultra:['#2a2df5','#e9e4d6','#ff3b2f','#0a0a0a'],acid:['#d7ff2f','#7a1cff','#ff2d8a','#0a0a0a'],bruise:['#2b0f3a','#ff2d8a','#d7ff2f','#f4eefa'],
 rust:['#f0d9b5','#c2410c','#14532d','#1c1007'],ice:['#d9f4ff','#0047ab','#ff5a1f','#06122b']};
const pick=(list,...n)=>list[Math.floor(hash(...n)*list.length)];
/** An endless poster series. Same seed, same posters. */
export function posters({seed=1,count=4,only=Object.keys(swatches),hold=3}={}){
 let start=Math.floor(hash(seed,99)*only.length);
 return{size:[800,800],seed,seamless:true,scenes:Array.from({length:count},(_,i)=>{const[bg,back,front,line]=swatches[only[(start+i)%only.length]];
  return{duration:hold,bg,transition:pick(['flood','tear','slices','shutter'],seed,i,1),transitionTime:.7,layers:[
   {id:'back',shape:pick(['spike','flower','circle','star','squircle'],seed,i,2),points:26,scale:1.15,stroke:false,enter:'none',fill:{type:pick(['halftone','halftone','hatch','flat'],seed,i,3),color:back,gap:26},fx:[['spin',{speed:.3}]]},
   {id:'front',shape:pick(['blob','star','heart','eye','bolt','flower'],seed,i,4),seed:seed+i,scale:.75,color:line,width:14,enter:'none',fill:{type:pick(['hatch','halftone','flat'],seed,i,5),color:front,gap:22},fx:[['boil',{amp:6}],['pulse',{bpm:96}]]}]}})}}

// A seed block is a whole design written out: every layer, position and colour, editable.
const TOKENS=['$bg','$ink','$pop','$alt'];
const short=v=>typeof v==='number'?Math.round(v*1e4)/1e4:v;
// swap colours wherever a layer can hold one
const paint=(l,f)=>{const o={...l};for(const k of['color','bg'])if(o[k]!==undefined)o[k]=f(o[k]);
 if(typeof o.fill==='string')o.fill=f(o.fill);else if(o.fill?.color)o.fill={...o.fill,color:f(o.fill.color)};
 if(o.misprint)o.misprint=o.misprint.map(f);return o};
/** The block for any directed piece. direct(words, {seed: block}) gives the same design back. */
export function seedBlock(doc){const[W,H]=doc.size,u=Math.min(W,H)/800,colors=doc.recipe.colors;
 const token=c=>{const i=colors.indexOf(c);return i<0?c:TOKENS[i]};
 return{base:doc.seed,colors:[...colors],scenes:doc.scenes.map((s,i)=>{const word=doc.words[i];
  return{...paint({bg:s.bg},token),duration:s.duration,transition:s.transition,transitionTime:s.transitionTime,layers:s.layers.map(l=>{const{x,y,...rest}=l,o=paint(rest,token);
   if(x!==undefined)o.at=[short(x/W),short(y/H)];if(o.scale!==undefined)o.scale=short(o.scale/u);if(o.unit!==undefined)o.unit=short(o.unit/u);if(o.maxWidth!==undefined)o.maxWidth=short(o.maxWidth/W);
   if(o.id==='word'||String(o.id).startsWith('row'))o.text=o.text===word?'$word':'$stack';
   return JSON.parse(JSON.stringify(o))})}})}}
const stack=w=>[...w.replace(/\s/g,'')].slice(0,8).join('\n');
/** Turns a block back into scenes, one per word. Scene blocks repeat if there are more words. */
export function fromBlock(words,block,[W,H]){const u=Math.min(W,H)/800,colors=block.colors||['#0a0a0a','#e9e4d6','#ff3b2f','#2a2df5'];
 const hex=c=>{const i=TOKENS.indexOf(c);return i<0?c:colors[i]};
 return words.map((word,i)=>{const s=block.scenes[i%block.scenes.length];if(!s||!Array.isArray(s.layers))throw Error(`seed block: scenes[${i%block.scenes.length}] needs a layers list`);
  const{layers,...scene}=s;return{duration:2.6,...scene,bg:hex(s.bg??'$bg'),layers:layers.map(l=>{const{at,...rest}=l,o=paint(rest,hex);
   o.x=(at?.[0]??.5)*W;o.y=(at?.[1]??.5)*H;if(o.scale!==undefined)o.scale*=u;if(o.unit!==undefined)o.unit*=u;if(o.maxWidth!==undefined)o.maxWidth*=W;
   if(o.text==='$word')o.text=word;else if(o.text==='$stack')o.text=stack(word);return o})}})}




// OKLCH to hex, so generated colours stay evenly bright across hues
function hex(L,C,H){const a=C*Math.cos(H/57.2958),b=C*Math.sin(H/57.2958),l=(L+.3963*a+.2158*b)**3,m=(L-.1056*a-.0639*b)**3,s=(L-.0895*a-1.2915*b)**3;
 return'#'+[4.0767*l-3.3077*m+.2310*s,-1.2684*l+2.6098*m-.3413*s,-.0042*l-.7034*m+1.7076*s].map(v=>{v=v<=.0031308?12.92*v:1.055*v**(1/2.4)-.055;return Math.round(Math.min(1,Math.max(0,v))*255).toString(16).padStart(2,'0')}).join('')}
const textSeed=v=>typeof v==='number'?v|0:[...String(v)].reduce((h,c)=>Math.imul(h^c.codePointAt(0),16777619),-2128831035)|0;
const VOICES={plain:{},wide:{stretch:1.7,tall:.8},tall:{stretch:.65,tall:2.2},slant:{slant:.38},sharp:{sharp:true},blade:{sharp:true,stretch:.7,tall:1.8,slant:.2},spaced:{tracking:4.5}};
const MOTIONS={boil:[['boil',{amp:5,fps:10}]],wave:[['wave',{amp:10,speed:3}]],pulse:[['pulse',{bpm:104,amp:.06}]],twist:[['twist',{amount:.3}],['boil',{amp:3}]],glitch:[['glitch',{amp:35,chance:.15}]]};
/** Everything a seed of your own can decide. Anything you leave out is rolled from its name. */
export const seedOptions={
 layout:['hero','bleed','stack','orbit','split','grid','mark','tile','tower'],
 lettering:Object.keys(VOICES),shapes:['super','sigil','spike','flower','blob','classic'],
 fill:['halftone','hatch','cross','scribble','echo','flat'],brush:['solid','ink','sketch','dots'],
 enter:['draw','slam','burst'],curve:['spring','back','snap','inOut'],motion:Object.keys(MOTIONS),
 transition:['flood','tear','slices','shutter','diagonal','blinds','checker','cut']};
const mine=new Map();
function check(r){for(const k in r){const v=r[k];if(k==='base')continue;
  if(k==='scenes'){if(!Array.isArray(v)||!v.length)throw Error('seed scenes must be a non-empty list');continue}
  if(k==='colors'){if(!(Array.isArray(v)&&v.length===4&&v.every(c=>/^#[0-9a-f]{6}$/i.test(c))))throw Error('seed colors must be 4 hex colours: background, ink, accent, second accent')}
  else if(k==='path'){if(typeof v!=='string')throw Error('seed path must be SVG path data')}
  else if(!Object.hasOwn(seedOptions,k))throw Error(`unknown seed choice "${k}". Use: base, colors, path, ${Object.keys(seedOptions).join(', ')}`);
  else if(!seedOptions[k].includes(v))throw Error(`seed ${k} "${v}" is not one of: ${seedOptions[k].join(', ')}`)}
 return r}
/** defineSeed('brand', {colors, layout, ...}) then direct(words, {seed: 'brand'}). */
export function defineSeed(name,choices){mine.set(String(name),structuredClone(check(choices)))}
/** direct(words, {seed, size}) — seed: a number, any text, a defined name, or an object of choices. invents a complete piece. Leave seed out for a fresh one; doc.seed lets you get it back. */
export function direct(words,{seed=Math.floor(Math.random()*2**31),size=[800,800],hold=2.6}={}){
 const list=(Array.isArray(words)?words:[words]).map(String);
 const own=typeof seed==='object'?check(seed):mine.get(String(seed))||{},base=textSeed(typeof seed==='object'?seed.base??1:own.base??seed);let n=0;
 const rnd=(a=0,b=1)=>a+hash(base,++n,71)*(b-a),pick=a=>a[Math.floor(rnd()*a.length)],choose=(key,list=seedOptions[key])=>{const rolled=pick(list);return own[key]??rolled},int=(a,b)=>Math.floor(rnd(a,b+1));
 if(own.scenes){const colors=own.colors||['#0a0a0a','#e9e4d6','#ff3b2f','#2a2df5'],doc={size,seed:base,seamless:true,words:list,recipe:{base,colors},dna:'custom block',scenes:fromBlock(list,own,size)};
  const errors=validate(doc);if(errors.length)throw Error('seed block: '+errors.join('; '));return doc}
 const[W,H]=size,u=Math.min(W,H)/800,hue=rnd(0,360),spread=pick([30,120,150,180,210]),ground=pick(['dark','paper','loud','deep']);
 const look={dark:[.16,.02,.95,.02,.68,.2],paper:[.94,.025,.17,.04,.6,.21],loud:[.84,.17,.17,.05,.48,.2],deep:[.36,.13,.96,.03,.82,.17]}[ground];
 let bg=hex(look[0],look[1],hue),ink=hex(look[2],look[3],hue+spread),pop=hex(look[4],look[5],hue+spread),alt=hex(look[4]+(ground==='dark'?.14:-.06),look[5]*.85,hue-spread/2);
 if(own.colors)[bg,ink,pop,alt]=own.colors;
 const layout=choose('layout'),transition=choose('transition',seedOptions.transition.slice(0,-1)),rolled=pick(['diagonal','tear','checker','flood','cut']),second=own.transition??rolled;
 const brush=choose('brush',['solid','ink','sketch','solid','dots']),enter=choose('enter'),curve=choose('curve'),fill=choose('fill'),gap=int(16,34),angle=pick([0,0,-.09,.09]);
 const rolledMotion=pick(Object.keys(MOTIONS)),motionName=own.motion??rolledMotion;
 const motion=motionName==='boil'?[['boil',{amp:rnd(2,8),fps:int(6,14)}]]:MOTIONS[motionName];
 const family=choose('shapes',['super','super','sigil','spike','flower','blob','classic']);
 const form=()=>own.path?{path:own.path}:family==='super'?{shape:'super',m:int(3,14),n1:rnd(.35,2),n2:rnd(.6,3),n3:rnd(.6,3)}:family==='sigil'?{shape:'sigil',seed:int(1,1e6),arms:int(3,7)}:family==='spike'?{shape:'spike',seed:int(1,999),points:int(7,30)}:family==='flower'?{shape:'flower',petals:int(3,13)}:family==='blob'?{shape:'blob',seed:int(1,999),wobble:rnd(.15,.4)}:{shape:pick(['star','heart','bolt','eye','spiral','squircle'])};
 const art=(id,x,y,scale,color=pop,extra={})=>{const f=form(),open=f.shape==='sigil'||f.shape==='spiral';return{id,...f,x,y,scale:scale*u,color:open?color:ink,width:open?22:12,brush,curve,enter,stroke:true,...(open?{}:{fill:{type:fill,color,gap}}),fx:motion,...extra}};
 // one lettering voice per piece
 const voiceName=choose('lettering'),voice=VOICES[voiceName];
 const type=(text,x,y,unit,max,color=ink)=>({...voice,id:'word',text,x,y,unit:unit*u*Math.min(1,1/(voice.tall||1)),maxWidth:max,color,width:Math.max(7,unit*u*(brush==='ink'?.55:.4)),brush:brush==='dots'||brush==='sketch'?'solid':brush,rotate:angle,enter,curve,delay:.2,misprint:rnd()<.4?[alt]:undefined,fx:[['boil',{amp:3*u}]]});
 const lines=(y,count)=>({id:'band',shape:'lines',count,gap:int(28,48),length:W*1.2/u,x:W/2,y,scale:u,color:alt,width:int(5,16),brush:'solid',enter:'draw',fx:[['wave',{amp:int(12,40),speed:rnd(1,4)}]]});
 const build={
  hero:t=>[art('a',W/2,H*.4,.8),type(t,W/2,H*.82,34,W*.86)],
  bleed:(t,i)=>[art('a',i%2?W*.9:W*.1,H*.8,1.35),type(t,W/2,H*.2,40,W*.84)],
  stack:t=>[art('a',W/2,H*.18,.3,alt),type(t,W/2,H*.56,62,W*.9),lines(H*.87,3)],
  orbit:t=>[0,1,2,3].map(k=>art('o'+k,W*(k%2?.82:.18),H*(k<2?.18:.82),.3,k%3?alt:pop)).concat(type(t,W/2,H/2,48,W*.82)),
  split:t=>[art('a',W/2,H*.3,.66),lines(H*.57,2),type(t,W/2,H*.78,44,W*.86)],
  grid:t=>[0,1,2,6,7,8].map(k=>art('g'+k,W*(.18+.32*(k%3)),H*(.18+.32*(k/3|0)),.27,k%2?alt:pop,{delay:k*.05})).concat(type(t,W/2,H/2,36,W*.84)),
  tile:t=>[-2,-1,0,1,2].map(k=>({...type(t,W/2+(k%2)*W*.07,H/2+k*H*.19,30,W*.92,k?(k%2?pop:alt):ink),id:'row'+k,delay:(k+2)*.08,misprint:undefined,tall:1,fx:[['wave',{amp:6*u,speed:k%2?3:-3}]]})),
  tower:t=>[art('a',W*.68,H*.5,.85),{...type([...t.replace(/\s/g,'')].slice(0,8).join('\n'),W*.2,H/2,Math.min(30,620/(Math.max(1,t.length)*9)),W*.24),leading:8}],
  mark:t=>[lines(H/2,int(9,15)),{id:'plate',shape:'circle',x:W/2,y:H/2,scale:.85*u,color:bg,fill:bg,stroke:false,enter:'none'},art('a',W/2,H*.43,.52),type(t,W/2,H*.66,22,W*.46)]}[layout];
 const scenes=list.map((t,i)=>({duration:hold,bg,transition:i%2?second:transition,transitionTime:.65,layers:build(t,i)}));
 const recipe={base,colors:[bg,ink,pop,alt],layout,lettering:voiceName,shapes:family,fill,brush,enter,curve,motion:motionName,transition,...(own.path?{path:own.path}:{})};
 return{size,seed:base,seamless:true,words:list,recipe,dna:[ground,layout,voiceName,family,fill,brush,enter,transition,motionName,Math.round(hue/30)*30%360].join(' '),scenes}}

export const Muse={TAU,clamp,lerp,hash,noise,ease,mix,length,resample,bounds,shapes,parsePath,solids,project,shadeSolid,KEYED,keyframes,route,supported,textContours,POINTS,pair,morph,modifiers,brushes,fills,transitions,loadImage,imageSource,validate,compile,drawCanvas,toSVG,deform,warpGL,createPlayer,riot,swatches,posters,seedBlock,fromBlock,seedOptions,defineSeed,direct};
export default Muse;

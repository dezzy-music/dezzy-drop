// Dezzy: motor 3D ligero que comparten la Ruleta y el ADN.
// La luz no se calcula: viene horneada en luz.png (design/viaje3d-hornea.html). Así aguanta un celular modesto.
import * as T from 'three';
export {T};
export const V=(x,y,z)=>new T.Vector3(x,y,z),TAU=Math.PI*2,cl=(x,a=0,b=1)=>Math.max(a,Math.min(b,x)),su=x=>{x=cl(x);return x*x*(3-2*x)},mx=(a,b,k)=>a+(b-a)*k;
export const UP=V(0,1,0),$=id=>document.getElementById(id);
export const dado=s=>()=>(s=(s*16807)%2147483647)/2147483647;
const Q=new URLSearchParams(location.search);
/** celular modesto: 4 GB o menos. Arranca con menos nitidez y mallas mas ligeras */
export const FLOJO=(navigator.deviceMemory||8)<=4||Q.get('flojo')=='1';
export const E={th:Q.get('t')||'o',quieto:Q.get('r')=='1',W:innerWidth,H:innerHeight,pie:+Q.get('p')||0,dpr:+Q.get('d')||Math.min(devicePixelRatio||1,FLOJO?1.35:1.75),pausa:false};
/** nitidez en calma: completa si la escena esta quieta (se dibuja una vez), casi completa si sigue con vida propia */
const DP=devicePixelRatio||1,NIT={fija:+Q.get('d')||Math.min(DP,2.5),viva:+Q.get('d')||Math.min(DP,FLOJO?1.6:2)};

// ---- dibujo ----
export const R=new T.WebGLRenderer({canvas:$('c'),antialias:true,alpha:true,powerPreference:'low-power',precision:'highp'});
R.toneMapping=T.ACESFilmicToneMapping;R.setClearColor(0,0);
const luz=await new T.TextureLoader().loadAsync('./luz.png');luz.colorSpace=T.NoColorSpace;luz.generateMipmaps=false;luz.minFilter=T.LinearFilter;
const U={r1:{value:new T.Color()},r2:{value:new T.Color()},gan:{value:1}};
export function exposicion(){R.toneMappingExposure=E.th=='c'?1.05:1.1;U.gan.value=E.th=='c'?1.3:1.02}
exposicion();
/** Material brilloso barato. o: c color, vc colores por vertice, met metal, br brillo, map, op, lado, mez (atributo que aclara u oscurece). */
export function mat(o={}){
 const m=new T.MeshMatcapMaterial({color:o.c??'#fff',vertexColors:!!o.vc,matcap:luz,map:o.map||null,transparent:o.op!=null,opacity:o.op??1,side:o.lado??T.FrontSide,depthWrite:o.op==null});
 m.onBeforeCompile=s=>{Object.assign(s.uniforms,U,{br:{value:o.br??1}});
  s.fragmentShader=s.fragmentShader.replace('uniform vec3 diffuse;','uniform vec3 diffuse;uniform vec3 r1;uniform vec3 r2;uniform float gan;uniform float br;'+(o.mez?'varying float vMez;':''))
   .replace(/#ifdef USE_MATCAP[\s\S]*?#endif/,'vec2 q=clamp(uv,.02,.98);vec3 A=texture2D(matcap,vec2(q.x*.5,q.y)).rgb;vec3 B=texture2D(matcap,vec2(.5+q.x*.5,q.y)).rgb;A*=A*4.;B*=B*4.;')
   .replace(/vec3 outgoingLight = [^;]*;/,(o.mez?'diffuseColor.rgb=vMez>0.?mix(diffuseColor.rgb,vec3(1.),vMez):diffuseColor.rgb*(1.+vMez);':'')+(o.met?'vec3 outgoingLight=diffuseColor.rgb*(B.g*gan+(A.b*r1+B.r*r2)*.6);':'vec3 outgoingLight=diffuseColor.rgb*(A.r*gan+A.b*r1+B.r*r2)+vec3(A.g*br);'));
  if(o.mez)s.vertexShader='attribute float mez;varying float vMez;\n'+s.vertexShader.replace('#include <begin_vertex>','#include <begin_vertex>\nvMez=mez;')};
 m.customProgramCacheKey=()=>`${!!o.met}${!!o.mez}`;return m}
export const metal=(c='#d5d7dc')=>mat({c,met:1}),negro=()=>mat({c:'#1a1a1e',br:.8}),rojo=()=>mat({c:'#e2402d'});
export const bola=new T.SphereGeometry(1,16,12);
/** para motas y foquitos: a ese tamano no se nota la diferencia y pesa cinco veces menos */
export const bolita=new T.SphereGeometry(1,8,5);
export const gris=()=>new T.Color(E.th=='c'?'#cfd3da':E.th=='t'?'#6d7684':'#3b3b41');
export const pon=(g,m,p,r)=>{const o=new T.Mesh(g,m);if(p)o.position.copy(p);if(r)o.rotation.set(...r);return o};
export function tubo(g,a,b,r,m,n=20){const v=b.clone().sub(a),o=new T.Mesh(new T.CylinderGeometry(r,r,v.length(),n),m);o.position.copy(a).addScaledVector(v,.5);o.quaternion.setFromUnitVectors(UP,v.normalize());g.add(o);return o}
/** muchas copias de una pieza en un solo dibujo; L=[{p,s,q,c}] */
export function copias(geo,m,L){const I=new T.InstancedMesh(geo,m,L.length),o=new T.Object3D();L.forEach((e,i)=>{o.position.copy(e.p);if(e.q)o.quaternion.copy(e.q);else o.quaternion.identity();typeof e.s=='number'?o.scale.setScalar(e.s):o.scale.copy(e.s);o.updateMatrix();I.setMatrixAt(i,o.matrix);if(e.c)I.setColorAt(i,e.c)});I.frustumCulled=false;return I}
export function polvo(n,pp,cj,r=.03){const a=dado(77),g=new T.Group();g.add(copias(bolita,mat(),[...Array(FLOJO?Math.round(n*.6):n)].map((_,i)=>({p:V((a()-.5)*cj[0],(a()-.5)*cj[1],(a()-.5)*cj[2]),s:r*(.4+a()*1.8),c:pal(pp[i%2],a())}))));g.userData.polvo=1;return g}
export const color=c=>new T.Color().setRGB(c[0]/255,c[1]/255,c[2]/255,T.SRGBColorSpace);
export const pal=(p,t)=>{t=cl(t)*(p.length-1);const i=Math.min(p.length-2,Math.floor(t));return color(p[i]).lerp(color(p[i+1]),t-i)};

// ---- colores de la portada: dos juegos de 9, uno por hebra ----
function viv([r,g,b]){r/=255;g/=255;b/=255;const M=Math.max(r,g,b),m=Math.min(r,g,b),d=M-m;let h=0,s=M?d/M:0,v=M;if(d)h=M==r?((g-b)/d+6)%6:M==g?(b-r)/d+2:(r-g)/d+4;if(s>.05)s=Math.min(.92,s*1.75+.1);v=Math.max(.34,Math.min(.88,v+.02));
 const f=n=>{const k=(n+h)%6;return Math.round(255*(v-v*s*Math.max(0,Math.min(k,4-k,1))))};return[f(5),f(3),f(1)]}
const lz=document.createElement('canvas');lz.width=lz.height=44;const lx=lz.getContext('2d',{willReadFrequently:true});
export const GRISES={pp:[Array(9).fill([120,122,130]),Array(9).fill([90,92,100])],px:null};
export function colores(img){lx.drawImage(img,0,0,44,44);const d=lx.getImageData(0,0,44,44).data,px=[];for(let i=0;i<1936;i++)px.push([d[i*4],d[i*4+1],d[i*4+2]]);
 // cada color es el promedio de un cuadrito para no caer en un pixel suelto
 const tono=(u,v)=>{const x=Math.round(cl(u,.05,.95)*43),y=Math.round(cl(v,.04,.96)*43),s=[0,0,0];let n=0;for(let j=-1;j<2;j++)for(let i=-1;i<2;i++){const p=px[cl(y+j,0,43)*44+cl(x+i,0,43)];for(let k=0;k<3;k++)s[k]+=p[k];n++}return s.map(q=>q/n)};
 return{px,pp:[.3,.74].map(u=>[...Array(9)].map((_,i)=>viv(tono(u+.12*Math.sin(i*2.1),.04+.92*i/8))))}}
let ff=0;
/** brillo del fondo y contraluces con los colores de la cancion */
export function ambiente(pp,x=50,y=32,f=1){const k={o:.42,c:.34,t:.3}[E.th]*f,a=pp[0][3],b=pp[1][6],g=`radial-gradient(75% 42% at ${x}% ${y}%,rgba(${a},${k}),transparent),radial-gradient(80% 40% at ${100-x}% ${y+44}%,rgba(${b},${k*.75}),transparent)`;
 fondo(g);
 const c=E.th=='c'?1:3;U.r1.value.copy(pal(pp[0],.4)).multiplyScalar(c);U.r2.value.copy(pal(pp[1],.75)).multiplyScalar(c*.85);pide()}
export function fondo(g){const v=$('f'+ff);if(v.dataset.g!=g){ff=1-ff;const n=$('f'+ff);n.style.background=g;n.dataset.g=g;n.style.opacity=1;v.style.opacity=0}}

// ---- portadas ----
const PO=new Map();
/** pide una portada a la app; f(textura) cuando llega. Guarda las ultimas 40. */
export function portada(id,s,f){const k=s+'/'+id;let e=PO.get(k);if(e){PO.delete(k);PO.set(k,e);if(e.t)f?.(e.t);else if(f)e.f.push(f);return e.t}
 e={f:f?[f]:[]};PO.set(k,e);const i=new Image();i.onload=()=>{const t=new T.Texture(i);t.colorSpace=T.SRGBColorSpace;t.anisotropy=4;t.needsUpdate=true;t.userData={id};e.t=t;e.f.splice(0).forEach(q=>q(t));pide()};i.onerror=()=>PO.delete(k);i.src=`/portada/${encodeURIComponent(id)}?s=${s}`;
 for(const[q,v]of PO){if(PO.size<=40)break;if(v.t&&!v.t.userData.uso){v.t.dispose();PO.delete(q)}else break}return null}
export function lienzo(w,h,f){const c=document.createElement('canvas');c.width=w;c.height=h;f(c.getContext('2d'));const t=new T.CanvasTexture(c);t.colorSpace=T.SRGBColorSpace;t.anisotropy=4;return t}
// funda de carton: una sola pieza; la orilla es clara y las dos caras llevan la portada
const gf=(()=>{const g=new T.BoxGeometry(1,1,.036),u=g.attributes.uv,b=new Float32Array(24).fill(1);for(let i=16;i<24;i++)b[i]=0;g.setAttribute('orilla',new T.BufferAttribute(b,1));return g})();
export function funda(){const m=new T.MeshBasicMaterial({color:gris(),toneMapped:false});m.userData.k={value:1};
 m.onBeforeCompile=s=>{s.uniforms.sombra=m.userData.k;s.vertexShader='attribute float orilla;varying float vO;varying float vL;\n'+s.vertexShader.replace('#include <begin_vertex>','#include <begin_vertex>\nvO=orilla;vec3 nn=normalize(mat3(modelMatrix)*normal);vL=.8+.2*max(0.,dot(nn,vec3(-.3,.45,.84)));');
  s.fragmentShader='uniform float sombra;varying float vO;varying float vL;\n'+s.fragmentShader.replace('#include <map_fragment>','#include <map_fragment>\ndiffuseColor.rgb=mix(diffuseColor.rgb,vec3(.72,.68,.62),vO)*vL*sombra;')};m.customProgramCacheKey=()=>'funda';
 const o=new T.Mesh(gf,m);o.pinta=t=>{if(m.map===t)return;if(!m.map!=!t)m.needsUpdate=true;m.map=t;m.color.set(t?'#fff':gris())};o.tono=k=>{m.userData.k.value=k};return o}
const surco=lienzo(4,512,x=>{const a=dado(3);for(let i=0;i<512;i++){const v=(i%8<4?14:62)+Math.sin(i*.042+2*Math.sin(i*.012))*14+a()*12;x.fillStyle=`rgb(${v},${v},${v+3})`;x.fillRect(0,i,4,1)}for(const g of[75,186,295,400]){x.fillStyle='#070708';x.fillRect(0,g,4,5)}});
surco.minFilter=T.LinearMipmapLinearFilter;
/** disco acostado: el brillo corre en rayos como en un vinilo de verdad. o.map = vinilo de color */
export function disco(r0,r1,o={}){const g=new T.RingGeometry(r0,r1,o.n||96,1),p=g.attributes.position,u=g.attributes.uv;if(!o.map)for(let i=0;i<p.count;i++){const a=Math.atan2(p.getY(i),p.getX(i));u.setXY(i,a/TAU+.5,(Math.hypot(p.getX(i),p.getY(i))-r0)/(r1-r0))}else for(let i=0;i<p.count;i++)u.setXY(i,p.getX(i)/r1/2+.5,p.getY(i)/r1/2+.5);
 const m=new T.ShaderMaterial({transparent:o.op!=null,side:T.DoubleSide,fog:true,toneMapped:false,uniforms:T.UniformsUtils.merge([T.UniformsLib.fog,{t:{value:null},op:{value:o.op??1},c1:{value:new T.Color('#fff')},base:{value:new T.Color(o.base||'#fff')},liso:{value:o.liso?1:0},fz:{value:o.fz??1}}]),
  vertexShader:'varying vec3 w;varying vec3 l;varying vec2 u;varying vec3 tw;\n#include <fog_pars_vertex>\nvoid main(){u=uv;l=position;vec4 q=modelMatrix*vec4(position,1.);w=q.xyz;tw=mat3(modelMatrix)*vec3(-position.y,position.x,0.);vec4 mvPosition=viewMatrix*q;gl_Position=projectionMatrix*mvPosition;\n#include <fog_vertex>\n}',
  fragmentShader:'uniform sampler2D t;uniform float op;uniform float liso;uniform float fz;uniform vec3 c1;uniform vec3 base;varying vec3 w;varying vec3 l;varying vec2 u;varying vec3 tw;\n#include <common>\n#include <fog_pars_fragment>\nvoid main(){vec3 c=liso>.5?base:texture2D(t,u).rgb*base;vec3 tt=normalize(tw);vec3 v=normalize(cameraPosition-w);float r=length(l.xy);float s=0.;vec3 h=normalize(normalize(vec3(-.4,.7,-.75))+v);float q=dot(tt,h);s+=pow(max(0.,1.-q*q),70.)*.55;h=normalize(normalize(vec3(.75,.6,.35))+v);q=dot(tt,h);vec3 e=c1*pow(max(0.,1.-q*q),110.)*.5;s*=.75+.25*sin(r*46.);gl_FragColor=vec4(c+(s+e)*fz,op);\n#include <colorspace_fragment>\n#include <fog_fragment>\n}'});
 m.uniforms.t.value=o.map||surco;const e=new T.Mesh(g,m);if(!o.parado)e.rotation.x=-Math.PI/2;return e}

// ---- paradas: cada una se arma la primera vez que hace falta ----
const cam=new T.PerspectiveCamera(45,1,.1,90);export {cam};
/** libera lo que ocupa un grupo; lo marcado con guarda se queda, para volver a usarlo */
export const suelta=o=>{if(o.userData.guarda)return;if(o.geometry&&o.geometry!==bola&&o.geometry!==bolita&&o.geometry!==gf&&!o.geometry.userData.fija)o.geometry.dispose();if(o.isInstancedMesh)o.dispose();if(o.material&&!Array.isArray(o.material))o.material.dispose();for(const h of o.children)suelta(h)};
export const PAR={};let vivas={};
export const olvida=(n)=>{for(const k of n?[n]:Object.keys(vivas)){const e=vivas[k];if(!e)continue;suelta(e.s);delete vivas[k]}};
export function parada(n){if(vivas[n])return vivas[n];const s=new T.Scene(),e=PAR[n]?.(s);if(!e)return null;e.s=s;if(e.nn)s.fog=new T.Fog(e.ni||(E.th=='c'?'#f4eef0':E.th=='t'?'#101a26':'#0b080c'),...e.nn);return vivas[n]=e}
/** alto que queda libre arriba de las barras: ahi se encuadra la escena, y lo demas sigue por detras */
export const alto=()=>Math.max(E.H*.45,E.H-E.pie);
export function camara(e,d=0,zo=0){const H=alto(),a=E.W/H,b=390/800;let f=e.f;if(a<b)f=2*Math.atan(Math.tan(f*Math.PI/360)*b/a)*180/Math.PI;cam.fov=f;cam.aspect=a;const L=Math.hypot(e.c[0]-e.m[0],e.c[1]-e.m[1],e.c[2]-e.m[2]),y=-d*L*.42;cam.position.set(e.c[0],e.c[1]+y,e.c[2]*(1+zo));cam.lookAt(e.m[0],e.m[1]+y,e.m[2]);
 if(e.sube||H!=E.H)cam.setViewOffset(E.W,H,0,(e.sube||0)*H,E.W,E.H);else cam.clearViewOffset();cam.updateProjectionMatrix()}
// ---- ciclo: 60 cuadros mientras algo se mueve, 30 en calma, nada si la escena esta quieta (CALMA.fija); si el celular no puede, baja la nitidez ----
export const CALMA={fija:false};
let vivo=0,ult=0,sucio=true,ciclo=null,ms=16,nm=0;
export const pide=(t=0)=>{sucio=true;vivo=Math.max(vivo,performance.now()+t)};
export function mide(){E.W=innerWidth;E.H=innerHeight;if(!E.W||!E.H)return;pone(E.dpr);pide()}
let puesta=0,afilada=false;
function pone(d){puesta=d;R.setPixelRatio(d);R.setSize(E.W,E.H,false)}
addEventListener('resize',mide);mide();
export function arranca(f){ciclo=f;requestAnimationFrame(vuelta)}
let ant=0;
function vuelta(t){requestAnimationFrame(vuelta);if(E.pausa||!E.W){ant=t;return}const movido=performance.now()<vivo,calma=!movido;const real=t-ant;ant=t;
 if(movido&&real<120&&!Q.get('d')){ms+=(real-ms)*.06;if(++nm>24&&ms>28&&E.dpr>1){E.dpr=Math.max(1,E.dpr*.85);nm=0;ms=20;mide()}}
 // al terminar de moverse se dibuja con toda la nitidez; al volver a moverse, con la que aguante el celular
 if(movido){if(afilada){afilada=false;if(puesta!=E.dpr)pone(E.dpr)}}else if(performance.now()-vivo>160){afilada=true;const n=E.quieto||CALMA.fija?NIT.fija:NIT.viva;if(puesta!=n){pone(n);sucio=true}}
 if(calma&&!sucio&&(E.quieto||CALMA.fija||t-ult<(FLOJO?40:31)))return;const dt=Math.min(.05,(t-ult)/1000);ult=t;sucio=false;ciclo(t/1000,dt)}
export const pinta=e=>R.render(e.s,cam);
/** un fondo desenfocado: se dibuja en chiquito y se estira; no cuesta nada por cuadro */
export function borroso(id,n,op,w=36){const c=$(id);if(!n){c.style.opacity=0;return}const e=parada(n);if(!e)return;const h=Math.round(w*E.H/E.W);camara(e);R.setPixelRatio(1);R.setSize(w*4,h*4,false);R.render(e.s,cam);c.width=w;c.height=h;const x=c.getContext('2d');x.imageSmoothingQuality='high';x.drawImage(R.domElement,0,0,w,h);const g=document.createElement('canvas');g.width=w;g.height=h;const y=g.getContext('2d');y.globalAlpha=.2;for(let i=0;i<9;i++)y.drawImage(c,(i%3-1)*1.4,(Math.floor(i/3)-1)*1.4);const G=c.getContext('2d');c.width=w*6;c.height=h*6;G.imageSmoothingQuality='high';G.drawImage(g,0,0,w*6,h*6);c.style.opacity=op;c.dataset.op=op;olvida(n);mide()}
/** alto (en px de pantalla) de lo que tapan las barras de abajo; 0 = sin barras. El borroso empieza bastante antes */
const vidrio=h=>{const v=document.getElementById('vidrio');v.style.display=h>0?'block':'none';v.style.height=Math.min(E.H*.6,h*1.25+90)+'px'};
export const API={vidrio,pie(v){E.pie=+v||0;pide()},pausa(v){E.pausa=v;if(!v)pide()},tema(t){E.th=t;exposicion();olvida();pide()}};
window.V=API;

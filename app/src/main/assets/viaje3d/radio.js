// Dezzy: la radio inmersiva. Cuatro escenas (mundo, pais, ciudad, aparato): el planeta (se gira con el dedo), tu pais en relieve con una antena por emisora, y el aparato que suena.
// El planeta es UNA imagen horneada una vez (radio/mundo.png + paises.json, ver design/e114-radio-datos.py): quieto no gasta, y no hay puntos sueltos.
import{T,V,TAU,UP,E,pal,lienzo,gris,polvo,copias,bola,bolita,FLOJO,portada,pide,cam,cl,su,mx,dado,API}from'./motor.js';
import{S,corre,mat,met,neg,luzm,halo,piso,rb,cil,en,malla,NB,junta,caratula,letra}from'./piezas.js';

const cargaImg=u=>new Promise((ok,no)=>{const i=new Image;i.onload=()=>ok(i);i.onerror=no;i.src=u});
const[MK,PA]=await Promise.all([cargaImg('./radio/mundo.png'),fetch('./radio/paises.json').then(r=>r.json())]);
const W=1024,H=512,L0=-88,CY=.3,R0=1.95,D2R=Math.PI/180;
const esf=(la,lo,r,l0=L0)=>{la*=D2R;lo=(lo-l0)*D2R;return V(r*Math.cos(la)*Math.sin(lo),r*Math.sin(la),r*Math.cos(la)*Math.cos(lo))};
// ruido barato para que la tierra y el relieve no se vean lisos
const AZ=(()=>{const a=new Float32Array(4096),z=dado(4177);for(let i=0;i<4096;i++)a[i]=z();return a})(),hz=(a,b)=>AZ[(Math.imul(a,73856093)^Math.imul(b,19349663))>>>7&4095];
const nz=(x,y)=>{const i=Math.floor(x),j=Math.floor(y);let u=x-i,v=y-j;u=u*u*(3-2*u);v=v*v*(3-2*v);return(hz(i,j)*(1-u)+hz(i+1,j)*u)*(1-v)+(hz(i,j+1)*(1-u)+hz(i+1,j+1)*u)*v};
const ruido=(x,y,o=3)=>{let r=0,a=.5;for(let k=0;k<o;k++){r+=a*(1-Math.abs(2*nz(x,y)-1));const t=x*1.6-y*1.2+7.3;y=x*1.2+y*1.6+3.1;x=t;a*=.5}return cl(r*(o>2?1.12:1.5))};
const hash=t=>{let h=7;for(let i=0;i<t.length;i++)h=(h*31+t.charCodeAt(i))%2147483647;return h||1};

// ---- la tierra: mascara blanca/negra del planeta (se lee una vez) ----
let MA=null;const masc=()=>MA||(()=>{const c=document.createElement('canvas');c.width=W;c.height=H;const x=c.getContext('2d',{willReadFrequently:true});x.drawImage(MK,0,0,W,H);const d=x.getImageData(0,0,W,H).data,m=new Uint8Array(W*H);for(let i=0;i<W*H;i++)m[i]=d[i*4];return MA=m})();
// la tierra como recorte: sirve para pintar cada pais sin salirse de la costa
let RE=null;const recorte=()=>RE||(()=>{const M=masc(),c=document.createElement('canvas');c.width=W;c.height=H;const x=c.getContext('2d'),im=x.createImageData(W,H);for(let i=0;i<W*H;i++)im.data[i*4+3]=255*su((M[i]/255-.3)/.4);x.putImageData(im,0,0);return RE=c})();
const fuerza=n=>cl(Math.log10(n+1)/3.7),TW=2048,TH=1024,G2=TW/360;
/** contorno de un pais en grados -> lienzo; w,n = esquina de arriba a la izquierda, k = pixeles por grado */
const traza=(c,p,w,n,k)=>{c.beginPath();for(const o of[-360,0,360])for(const q of p.p){for(let i=0;i<q.length;i+=2){const X=(q[i]+o-w)*k,Y=(n-q[i+1])*k;i?c.lineTo(X,Y):c.moveTo(X,Y)}c.closePath()}};
const caja=p=>p.b||=(()=>{let a=1e9,b=-1e9,c=1e9,d=-1e9;for(const q of p.p)for(let i=0;i<q.length;i+=2){a=Math.min(a,q[i]);b=Math.max(b,q[i]);c=Math.min(c,q[i+1]);d=Math.max(d,q[i+1])}return[a,b,c,d]})();
const css=(c,a=1)=>{const q=c.clone().convertLinearToSRGB();return`rgba(${[q.r,q.g,q.b].map(v=>Math.round(255*cl(v)))},${a})`};
/** el nombre de un pais sobre su tierra, si cabe */
function nombre(c,q,t,w,n,k,co,bo){if(!t)return;const p=PA[q],[a,b,s0,s1]=caja(p),cs=Math.max(.3,Math.cos(p.c[1]*D2R)),m=t.length>9&&t.includes(' ')?t.indexOf(' ',t.length/2-3):-1,L=m>0?[t.slice(0,m),t.slice(m+1)]:[t],
 z=Math.min(6,(b-a)*cs/Math.max(...L.map(v=>v.length))*1.4,(s1-s0)/L.length*.75)*k;if(z<15/G2*k)return;c.save();c.textAlign='center';c.textBaseline='middle';c.lineJoin='round';c.translate((p.c[0]-w)*k,(n-p.c[1])*k);c.scale(1/cs,1);c.font=`800 ${z}px Letra`;c.strokeStyle=bo;c.fillStyle=co;c.lineWidth=z*.2;L.forEach((v,i)=>{const y=(i-(L.length-1)/2)*z*1.05;c.strokeText(v,0,y);c.fillText(v,0,y)});c.restore()}
/** el planeta pintado como un mapa: mar liso, cada pais con su borde y su nombre; mas emisoras = color mas lleno. Sin luces encima. Se guarda mientras no cambie nada */
const PLS={};
function planeta(gz,cc,pp,nom={}){const k=[E.th,gz?'g':pp[0][4]+'/'+pp[1][6],cc.length,cc.reduce((a,b)=>a+b[1],0),Object.keys(nom).length].join('|');const cj=gz?'g':'c',PL=PLS[cj];if(PL?.k==k)return PL;PL?.map.dispose();
 const cl_=E.th=='c',N=new Map(cc),mar=new T.Color(gz?(cl_?'#dfe3ea':'#1d2027'):cl_?'#dbe5f0':E.th=='t'?'#14202f':'#0e141f'),tie=new T.Color(cl_?'#f4f5f7':'#39414f'),vivo=cl_?pal(pp[0],.5):pal(pp[0],.55).multiplyScalar(.55),orilla=cl_?'rgba(40,52,74,.5)':'rgba(8,11,18,.85)';
 const map=lienzo(TW,TH,c=>{const l=document.createElement('canvas');l.width=TW;l.height=TH;const x=l.getContext('2d');x.imageSmoothingQuality='high';x.drawImage(recorte(),0,0,TW,TH);x.globalCompositeOperation='source-atop';x.fillStyle=css(tie);x.fillRect(0,0,TW,TH);x.lineJoin='round';
  if(!gz)for(const q in PA){traza(x,PA[q],-180,90,G2);const n=N.get(q)||0;x.fillStyle=css(tie.clone().lerp(vivo,n?.15+.85*fuerza(n)**1.4:0));x.fill()}
  for(const q in PA){traza(x,PA[q],-180,90,G2);x.strokeStyle=orilla;x.lineWidth=2.2;x.stroke()}
  c.fillStyle=css(mar);c.fillRect(0,0,TW,TH);c.strokeStyle=cl_?'rgba(40,70,110,.12)':'rgba(255,255,255,.06)';c.lineWidth=1.5;c.beginPath();for(let i=0;i<24;i++){c.moveTo(i*TW/24,0);c.lineTo(i*TW/24,TH)}for(let i=1;i<12;i++){c.moveTo(0,i*TH/12);c.lineTo(TW,i*TH/12)}c.stroke();
  // la costa: la misma tierra un poco mas grande y oscura detras
  c.save();c.shadowColor=cl_?'rgba(40,52,74,.55)':'rgba(0,0,0,.9)';c.shadowBlur=5;c.drawImage(l,0,0);c.restore();c.drawImage(l,0,0);
  if(!gz)for(const q in PA)nombre(c,q,nom[q],-180,90,G2,cl_?'#1b2333':'#fff',cl_?'rgba(255,255,255,.85)':'rgba(8,11,18,.8)')});
 map.anisotropy=8;return PLS[cj]={k,map}}
/** el pais elegido, en su propio parche nitido encima del planeta */
function parche(c,pp,t){const p=PA[c],[a,b,s0,s1]=caja(p),m=1.5,w=a-m,e=b+m,n=Math.min(89.9,s1+m),s=Math.max(-89.9,s0-m),k=Math.min(24,1024/Math.max(e-w,n-s)),cw=Math.ceil((e-w)*k),ch=Math.ceil((n-s)*k),cl_=E.th=='c',f=pal(pp[0],cl_?.3:.8);if(!cl_)f.lerp(new T.Color('#fff'),.12);
 const map=lienzo(cw,ch,x=>{x.lineJoin='round';traza(x,p,w,n,k);x.fillStyle=css(f);x.fill();x.strokeStyle=cl_?'#1b2333':'#fff';x.lineWidth=Math.max(4,k*.42);x.stroke();
  if(b-a>4){x.globalCompositeOperation='destination-in';const M=recorte(),q=document.createElement('canvas');q.width=cw;q.height=ch;const y=q.getContext('2d');for(const o of[-360,0,360])y.drawImage(M,(-180+o-w)*k,(n-90)*k,360*k,180*k);x.drawImage(q,0,0);x.globalCompositeOperation='source-over'}nombre(x,c,t,w,n,k,cl_?'#fff':'#12151d',cl_?'rgba(20,26,40,.75)':css(f,.9))});map.anisotropy=8;
 const g=new T.SphereGeometry(R0*1.0025,Math.max(6,Math.ceil((e-w)/4)),Math.max(6,Math.ceil((n-s)/4)),(w+180)*D2R,(e-w)*D2R,(90-n)*D2R,(n-s)*D2R);return new T.Mesh(g,new T.MeshBasicMaterial({map,transparent:true,depthWrite:false,toneMapped:false,fog:false}))}

/** capa de aire del planeta */
const aire=(r,c,k=1)=>new T.Mesh(new T.SphereGeometry(r,40,24),new T.ShaderMaterial({transparent:true,depthWrite:false,side:T.BackSide,blending:NB(),uniforms:{c:{value:c},k:{value:k*(E.th=='c'?.8:1.25)}},
 vertexShader:'varying vec3 n,v;void main(){vec4 p=modelViewMatrix*vec4(position,1.);n=normalize(normalMatrix*normal);v=normalize(-p.xyz);gl_Position=projectionMatrix*p;}',
 fragmentShader:'uniform vec3 c;uniform float k;varying vec3 n,v;void main(){float a=pow(clamp(-dot(n,v),0.,1.)*1.9,3.2);gl_FragColor=vec4(c,clamp(a*k,0.,1.));}'}));
const grad=lienzo(8,256,x=>{const g=x.createLinearGradient(0,0,0,256);g.addColorStop(0,'rgba(255,255,255,0)');g.addColorStop(1,'#fff');x.fillStyle=g;x.fillRect(0,0,8,256)});
const rayoMat=()=>new T.MeshBasicMaterial({map:grad,transparent:true,opacity:.35,depthWrite:false,blending:NB(),fog:false,toneMapped:false,side:T.DoubleSide});
const base=(r0,r1,h)=>{const g=new T.CylinderGeometry(r0,r1,h,10,1,true);g.translate(0,h/2,0);return g};
const arro=(r,g,m,rx=Math.PI/2)=>{const o=new T.Mesh(new T.TorusGeometry(r,g,5,40),m);o.rotation.x=rx;return o};

// ---- lo que el dedo le dice al planeta ----
let LC=[];
const G={lon:L0,tl:L0,lat:.25,tla:.25,arr:false};
const angDif=(a,b)=>{let d=(b-a)%360;if(d>180)d-=360;if(d<-180)d+=360;return d};
const centro=c=>{const p=PA[c];if(!p)return;G.tl=p.c[0];G.tla=cl(p.c[1]*D2R*.55+.12,-.5,.8)};

/** papel mate: solo una luz suave de lado, sin reflejos */
const mate=m=>new T.ShaderMaterial({toneMapped:false,uniforms:{t:{value:m},s:{value:E.th=='c'?.82:.62}},vertexShader:'varying vec2 u;varying vec3 n;void main(){u=uv;n=normalize(normalMatrix*normal);gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
 fragmentShader:'uniform sampler2D t;uniform float s;varying vec2 u;varying vec3 n;void main(){float k=s+(1.06-s)*smoothstep(-.1,1.,dot(normalize(n),normalize(vec3(-.35,.5,.8))));gl_FragColor=vec4(texture2D(t,u).rgb*k,1.);\n#include <colorspace_fragment>\n}'});
// ---- el mundo ----
let BO=null;
function mundo(s,x){const gz=S.carga,pp=S.pp,cc=(x.cc||[]).filter(a=>PA[a[0]]),spin=new T.Group(),tilt=new T.Group(),t=planeta(gz,cc,pp,x.nom);LC=cc;
 if(x.sel&&!G.arr){centro(x.sel);G.lon=G.tl;G.lat=G.tla;G.arr=true}
 const q=new T.Mesh(new T.SphereGeometry(R0,72,40),mate(t.map));q.rotation.y=-Math.PI/2-L0*D2R;spin.add(q);BO=q;
 if(!gz){const a=aire(R0*1.1,pal(pp[0],.6),.3);a.position.y=CY;s.add(a);s.add(polvo(40,pp,[5.4,7,4],.011))}
 tilt.add(spin);tilt.position.y=CY;s.add(tilt);let ult=null,pa=null;
 const pon=()=>{const c=S.x.sel;ult=c;if(pa){pa.material.map.dispose();spin.remove(pa);pa.geometry.dispose();pa.material.dispose();pa=null}if(!PA[c]||gz)return;pa=parche(c,pp,x.nom?.[c]);pa.rotation.y=q.rotation.y;spin.add(pa)};pon();
 return{sinGris:1,fija:1,c:[0,1.2,11],m:[0,.02,0],f:41,nn:[14,26],luz:[50,32,.5],
  tic(tt,dt){const k=Math.min(1,dt*6),dl=angDif(G.lon,G.tl),da=G.tla-G.lat;if(Math.abs(dl)>.02||Math.abs(da)>.002){G.lon+=E.quieto?dl:dl*k;G.lat+=E.quieto?da:da*k;pide(80)}else{G.lon=G.tl;G.lat=G.tla}
   spin.rotation.y=(L0-G.lon)*D2R;tilt.rotation.x=G.lat;if(ult!=S.x.sel)pon()}}}
/** que pais hay en ese punto de la tierra; si el dedo cae cerca (paises chicos), el de la orilla mas proxima */
const dentro=(p,lo,la)=>{let d=false;for(const o of[-360,0,360])for(const q of p.p)for(let i=0,j=q.length-2;i<q.length;j=i,i+=2){const xi=q[i]+o,yi=q[i+1],xj=q[j]+o,yj=q[j+1];if(yi>la!=yj>la&&lo<(xj-xi)*(la-yi)/(yj-yi)+xi)d=!d}return d};
const paisEn=(lo,la)=>{let m=null,md=6;const cs=Math.cos(la*D2R);for(const c in PA){const p=PA[c];if(dentro(p,lo,la))return c;for(const q of p.p)for(let i=0;i<q.length;i+=2){const d=Math.hypot(angDif(lo,q[i])*cs,q[i+1]-la);if(d<md){md=d;m=c}}}return m};
const th_=(pp,i)=>E.th=='c'?pal(pp[i%2],.4):pal(pp[i%2],.8).lerp(new T.Color('#fff'),.35);

const gCara=new T.CircleGeometry(.26,32),gAro=new T.RingGeometry(.26,.294,36);
const carita=id=>{const o=new T.Group(),f=new T.Mesh(gCara,new T.MeshBasicMaterial({color:gris(),toneMapped:false,fog:false})),ar=new T.Mesh(gAro,new T.MeshBasicMaterial({color:'#fff',toneMapped:false,fog:false}));f.position.z=.001;o.add(ar,f);let ya=!id;o.trae=()=>{if(ya)return;ya=true;portada(id,160,t=>{f.material.map=t;f.material.color.set('#fff');f.material.needsUpdate=true;pide()})};return o};
// las telas pintadas (madera, rejilla, caratula, ventanas) se hacen una vez y se reusan
const TE={},tela=(k,f)=>TE[k]||=f();

// ---- tu pais en relieve, con una antena por emisora ----
let AN=[];
function pais(s,x){const pp=S.pp,c=x.cc,P0=PA[c],th=E.th,cl_=th=='c',ants=(x.ants||[]).slice(0,24);
 const PO=(P0?P0.p:[[...Array(24)].flatMap((_,i)=>[Math.cos(i/24*TAU)*3,Math.sin(i/24*TAU)*3])]),g=new T.Group();
 let a0=1e9,a1=-1e9,b0=1e9,b1=-1e9;for(const p of PO)for(let i=0;i<p.length;i+=2){a0=Math.min(a0,p[i]);a1=Math.max(a1,p[i]);b0=Math.min(b0,p[i+1]);b1=Math.max(b1,p[i+1])}
 const cx=(a0+a1)/2,cy=(b0+b1)/2,cs=Math.cos(cy*D2R),K=Math.min(4.3/((a1-a0)*cs||1),4/((b1-b0)||1)),pr=(lo,la)=>[(lo-cx)*cs*K,(la-cy)*K],
  col=t=>cl_?pal(pp[0],.95-.75*t).lerp(new T.Color('#fff'),.25*(1-t)):pal(pp[0],.12+.6*t);
 piso(s,pal(pp[1],cl_?.55:.16),-.14,14);
 // losa: la silueta levantada
 for(const p of PO){const sh=new T.Shape();for(let i=0;i<p.length;i+=2){const[X,Y]=pr(p[i],p[i+1]);i?sh.lineTo(X,Y):sh.moveTo(X,Y)}const o=new T.Mesh(new T.ExtrudeGeometry(sh,{depth:.2,bevelEnabled:true,bevelSize:.02,bevelThickness:.02,bevelSegments:1}),mat({r:.35,x:{color:col(.1)}}));o.rotation.x=-Math.PI/2;o.position.y=-.1;g.add(o)}
 // relieve: una malla chica, solo donde hay pais
 const S0=80,PASO=FLOJO?5.5:4,CW=Math.ceil(((a1-a0)*cs*K+.9)*S0),CH=Math.ceil(((b1-b0)*K+.9)*S0),cv=document.createElement('canvas');cv.width=CW;cv.height=CH;const cx2=cv.getContext('2d',{willReadFrequently:true});cx2.filter='blur(5px)';cx2.fillStyle='#fff';
 for(const p of PO){cx2.beginPath();for(let i=0;i<p.length;i+=2){const[X,Y]=pr(p[i],p[i+1]);const q=[CW/2+X*S0,CH/2-Y*S0];i?cx2.lineTo(...q):cx2.moveTo(...q)}cx2.fill()}
 const I=cx2.getImageData(0,0,CW,CH).data,sd=hash(c||'x')%97,alt=(X,Y)=>cl(.6*ruido(X*1.2+sd,Y*1.2,2)+.12*ruido(X*4,Y*4,2)+.08),
  pg=new T.PlaneGeometry(CW/S0,CH/S0,Math.round(CW/PASO),Math.round(CH/PASO)),pos=pg.attributes.position,cc=[],ok=[],msk=(X,Y)=>{const u=Math.min(CW-1,Math.max(0,Math.round(CW/2+X*S0))),v=Math.min(CH-1,Math.max(0,Math.round(CH/2-Y*S0)));return I[(v*CW+u)*4]/255};
 for(let i=0;i<pos.count;i++){const X=pos.getX(i),Y=pos.getY(i),m=msk(X,Y),e=cl((m-.45)*2.2),h=alt(X,Y);pos.setZ(i,.1+e*(.03+h*.5));ok[i]=m>.45;const q=col(cl(.34+h*.95));cc.push(q.r,q.g,q.b)}
 const ix=pg.index.array,idx=[];for(let i=0;i<ix.length;i+=3)if(ok[ix[i]]&&ok[ix[i+1]]&&ok[ix[i+2]])idx.push(ix[i],ix[i+1],ix[i+2]);pg.setIndex(idx);pg.setAttribute('color',new T.Float32BufferAttribute(cc,3));pg.computeVertexNormals();
 const re=new T.Mesh(pg,mat({r:.62,vc:1}));re.rotation.x=-Math.PI/2;g.add(re);
 // antenas: donde dice el dato; si la emisora no trae lugar, repartidas dentro de la silueta con una semilla fija
 const pts=[],usadas=[];ants.forEach((a,i)=>{let X,Y,y=null;const tiene=a.la!=null&&a.lo!=null&&!(a.la==0&&a.lo==0);if(tiene){[X,Y]=pr(a.lo,a.la);if(msk(X,Y)<.6)y=null;else y=1}
  if(y==null){const z=dado(hash(a.id)+i);let bx=0,by=0,mejor=-1;for(let n=0;n<60;n++){const u=(z()-.5)*(CW/S0-.9),v=(z()-.5)*(CH/S0-.9);if(msk(u,v)<.8)continue;const d=usadas.reduce((m,p)=>Math.min(m,Math.hypot(p[0]-u,p[1]-v)),9);if(d>mejor){mejor=d;bx=u;by=v}if(d>.45)break}X=bx;Y=by}
  usadas.push([X,Y]);const h=.5+.9*cl(a.w??.3),z0=.1+.03+alt(X,Y)*.5;pts.push({X,Y,z0,h})});
 const cn=[],pu=[],an=[],cT=i=>th_(pp,i),qq=new T.Quaternion().setFromAxisAngle(new T.Vector3(1,0,0),Math.PI/2);
 pts.forEach((p,i)=>{const k=cT(i);cn.push({p:V(p.X,p.z0+p.h/2,-p.Y),s:V(1,p.h,1),c:k});pu.push({p:V(p.X,p.z0+p.h,-p.Y),s:.06,c:k});an.push({p:V(p.X,p.z0+.03,-p.Y),s:.2,q:qq,c:k})});
 if(pts.length){const cm=mat({r:.4});g.add(copias(new T.ConeGeometry(.05,1,6),cm,cn),copias(bolita,new T.MeshBasicMaterial({color:'#fff'}),pu));
  const rm=new T.MeshBasicMaterial({transparent:true,opacity:.8,depthWrite:false,blending:NB(),fog:false,toneMapped:false});g.add(copias(new T.TorusGeometry(1,.05,4,28),rm,an))}
 g.rotation.set(.42,-.3,0);g.scale.setScalar(.66);g.position.set(-.1,.5,.2);s.add(g);g.updateMatrixWorld(true);
 // la antena que esta elegida: rayo, aros y brillo
 const sel=new T.Group(),ra=new T.Mesh(base(.03,.05,1.1),rayoMat()),ri=[arro(.16,.012,luzm('#fff')),arro(.26,.009,luzm('#fff'))];ri.forEach(o=>{o.material.transparent=true;o.position.y=.03;sel.add(o)});sel.add(ra);const hl=halo(cT(0),.9,.8);hl.position.y=.2;sel.add(hl);sel.visible=false;g.add(sel);
 // las caritas de las mas escuchadas (y la elegida): su logo en un circulo
 const pins=pts.map((p,i)=>{const o=carita(ants[i].id);o.position.copy(g.localToWorld(V(p.X,p.z0+p.h+.3,-p.Y)));o.lookAt(V(0,4.8,9.4));s.add(o);return o});
 AN=pts.map(p=>g.localToWorld(V(p.X,p.z0+p.h*.7,-p.Y)));
 let vis=-2,k0=0;
 return{sube:-.056,c:[0,4.8,9.4],m:[0,.2,0],f:38,nn:[10.5,20],luz:[50,36,1],
  tic(t,dt){const i=Math.max(0,Math.min(pts.length-1,G.ant|0)),p=pts[i];if(vis!=i){vis=i;pins.forEach((o,j)=>{o.visible=j<5||j==i;if(o.visible)o.trae()})}
   if(p){sel.visible=true;sel.position.set(p.X,p.z0,-p.Y);const f=E.quieto?0:t;ri.forEach((o,j)=>{const z=1+.4*((f*.8+j*.5)%1);o.scale.setScalar(z);o.material.opacity=.9*(1-((f*.8+j*.5)%1)*.8)})}
   pins.forEach((o,j)=>{if(!o.visible)return;const w=j==i?1.3:1;o.scale.x+=(w-o.scale.x)*(E.quieto?1:Math.min(1,dt*10));o.scale.y=o.scale.z=o.scale.x;if(Math.abs(w-o.scale.x)>.01)pide(60)})}}}

// ---- una ciudad (o region) de noche: cada torre alta es una emisora de ese lugar ----
function ciudad(s,x){const pp=S.pp,th=E.th,cl_=th=='c',ants=(x.ants||[]).slice(0,12),g=new T.Group(),z=dado(hash(String(x.k||'c'))+3);
 piso(s,pal(pp[1],cl_?.55:.14),-.12,14);
 const ve=tela('ve'+cl_,()=>lienzo(256,512,c=>{let q=21;for(let j=0;j<20;j++)for(let i=0;i<8;i++){q=(q*16807)%2147483647;if(q%100<(cl_?22:58)){c.fillStyle=cl_?'#2b3a52':['#ffd58c','#ffe9bd','#ffb766','#cfe2ff'][q%4];c.globalAlpha=.55+.45*((q%71)/71);c.fillRect(i*32+8,j*25.6+6,16,13)}}}));
 // la costa: a su izquierda queda el agua
 const mar=a=>-1.35+.42*Math.sin(a*.75+.6);
 const B=[];for(let i=0;i<11;i++)for(let j=0;j<11;j++){const X=-2.6+i*.52,Y=-2.6+j*.52,d=Math.hypot(X-.25,Y);if(d>2.9||X<mar(Y)+.42)continue;B.push({X,Y,h:Math.max(.16,(1.5*Math.exp(-d*d/3)+.25)*(.45+.95*z()))})}
 // las torres de emisora: las casillas mas altas, separadas entre si
 const T0=[],orden=B.map((b,i)=>i).sort((a,b)=>B[b].h-B[a].h);for(const i of orden){if(T0.length>=ants.length)break;const b=B[i];if(T0.every(t=>Math.hypot(B[t].X-b.X,B[t].Y-b.Y)>.95))T0.push(i)}
 const esT=new Set(T0),m=mat({r:.5}),L=[];
 B.forEach((b,i)=>{if(esT.has(i))return;const t=cl(b.h/2);L.push({p:V(b.X,b.h/2,b.Y),s:V(.36,b.h,.36),c:S.carga?gris():cl_?pal(pp[0],.95-.35*t).lerp(new T.Color('#fff'),.55):pal(pp[i%2],.12+.5*t).multiplyScalar(.7)})});
 g.add(copias(new T.BoxGeometry(1,1,1),m,L));
 const TW=[];T0.forEach((bi,i)=>{const b=B[bi],a=ants[i],h=1.2+1.1*cl(a.w??.3);TW.push({X:b.X,Y:b.Y,h});});
 g.add(copias(new T.BoxGeometry(1,1,1),m,TW.map((t,i)=>({p:V(t.X,t.h/2,t.Y),s:V(.3,t.h,.3),c:S.carga?gris():th_(pp,i)}))));
 // las ventanas encendidas, en una sola pasada para todos los edificios
 if(!S.carga){ve.wrapS=T.RepeatWrapping;ve.repeat.set(3,1);const vg=new T.CylinderGeometry(.7071,.7071,1,4,1,true);vg.rotateY(Math.PI/4);
  g.add(copias(vg,new T.MeshBasicMaterial({map:ve,transparent:true,opacity:cl_?.4:.95,depthWrite:false,toneMapped:false}),[...L.map(o=>({p:o.p,s:V(o.s.x*1.02,o.s.y,o.s.z*1.02)})),...TW.map(t=>({p:V(t.X,t.h/2,t.Y),s:V(.306,t.h,.306)}))]))}
 // la tierra, la avenida iluminada y sus farolas
 const su=new T.Shape(),pz=[];for(let i=0;i<=60;i++){const q=-3.4+6.8*i/60;pz.push([mar(q)+.1,q])}su.moveTo(3.4,-3.4);pz.forEach(([a,b])=>su.lineTo(a,b));su.lineTo(3.4,3.4);
 const tl=new T.Mesh(new T.ExtrudeGeometry(su,{depth:.1,bevelEnabled:true,bevelSize:.03,bevelThickness:.02}),mat({r:.7,x:{color:S.carga?gris():cl_?'#e7e4df':th=='t'?'#23364b':'#19191f'}}));tl.rotation.x=Math.PI/2;tl.position.y=.01;g.add(tl);
 if(!S.carga){g.add(new T.Mesh(new T.TubeGeometry(new T.CatmullRomCurve3(pz.map(([a,b])=>V(a+.12,.05,b))),60,.018,4),luzm('#ffcf86')));g.add(copias(new T.SphereGeometry(.04,6,4),luzm('#ffe2b0'),pz.filter((_,i)=>i%3==1).map(([a,b])=>({p:V(a+.12,.1,b),s:V(1,1,1)}))))}
 g.rotation.y=-.42;g.position.x=.22;s.add(g);g.updateMatrixWorld(true);
 const sel=new T.Group(),ra=new T.Mesh(base(.03,.05,1.1),rayoMat()),ri=[arro(.16,.012,luzm('#fff')),arro(.26,.009,luzm('#fff'))];ri.forEach(o=>{o.material.transparent=true;sel.add(o)});ra.position.y+=.78;sel.add(ra);sel.visible=false;g.add(sel);
 const pins=TW.map((t,i)=>{const o=carita(ants[i].id);o.position.copy(g.localToWorld(V(t.X,t.h+.4,t.Y)));o.lookAt(V(0,5.2,8.4));s.add(o);return o});
 AN=TW.map(t=>g.localToWorld(V(t.X,t.h*.8,t.Y)));
 if(!S.carga){s.add(en(halo(pal(pp[0],.6),8.5,.8),0,1.5,-4));s.add(polvo(40,pp,[5,5,5],.012))}
 let vis=-2;
 return{sube:-.056,c:[0,5.2,8.4],m:[0,.98,0],f:44,nn:[9.5,17],luz:[50,36,1],
  tic(t,dt){const i=Math.max(0,Math.min(TW.length-1,G.ant|0)),p=TW[i];if(vis!=i){vis=i;pins.forEach((o,j)=>{o.visible=j<5||j==i;if(o.visible)o.trae()})}
   if(p){sel.visible=true;sel.position.set(p.X,p.h,p.Y);const f=E.quieto?0:t;ri.forEach((o,j)=>{const q=1+.4*((f*.8+j*.5)%1);o.scale.setScalar(q);o.material.opacity=.9*(1-((f*.8+j*.5)%1)*.8)})}
   pins.forEach((o,j)=>{if(!o.visible)return;const w=j==i?1.3:1;o.scale.x+=(w-o.scale.x)*(E.quieto?1:Math.min(1,dt*10));o.scale.y=o.scale.z=o.scale.x;if(Math.abs(w-o.scale.x)>.01)pide(60)})}}}

// ---- el aparato que suena ----
function madera(a,b){return lienzo(512,256,c=>{c.fillStyle=a;c.fillRect(0,0,512,256);let r=9;for(let i=0;i<260;i++){r=(r*16807)%2147483647;c.fillStyle=`rgba(${i%2?'40,18,6':b},${.04+.1*((r%97)/97)})`;c.fillRect(0,r%256,512,1+(r%3))}})}
function aparato(s,x){const pp=S.pp,th=E.th;piso(s,pal(pp[0],.6),-.52);s.add(en(halo(pal(pp[0],.6),8,.9),0,1.3,-2.4));
 const ri=new T.Group();for(let i=0;i<5;i++){const a=new T.Mesh(new T.TorusGeometry(1.75+i*.42,.02-.002*i,5,96),new T.MeshBasicMaterial({color:pal(pp[i%2],.65),transparent:true,opacity:.75-.14*i}));en(a,0,1.15,-1.3-i*.25);ri.add(a)}s.add(ri);
 const g=new T.Group(),md=tela('md'+(th=='c'),()=>madera(th=='c'?'#c08a58':'#8f5733','255,205,150')),w=mat({r:.35,x:{map:md}});g.add(rb(3.1,2,1.1,.3,w));g.add(en(rb(2.86,1.76,.1,.22,mat({r:.45,x:{color:'#f0e6d6'}})),0,0,.54));
 const t=tela('re',()=>malla('#cdb894','#6a5638',20,512));t.repeat.set(1.2,1.2);g.add(en(new T.Mesh(new T.CylinderGeometry(.66,.66,.06,56),[mat({x:{color:'#6a5638'}}),mat({r:.9,x:{map:t}}),mat()]),-.66,.02,.6,Math.PI/2));g.add(en(new T.Mesh(new T.TorusGeometry(.67,.045,8,64),met('#d8b98a',.2)),-.66,.02,.62));
 const cu=tela('cu',()=>lienzo(512,512,c=>{c.fillStyle='#17110d';c.beginPath();c.arc(256,256,256,0,7);c.fill();const q=c.createRadialGradient(256,256,20,256,256,250);q.addColorStop(0,'#ffbf73cc');q.addColorStop(1,'#ff9a4a11');c.fillStyle=q;c.fillRect(0,0,512,512);c.strokeStyle=c.fillStyle='#fff3dc';c.textAlign='center';c.textBaseline='middle';c.font='800 38px Letra';for(let i=0;i<=40;i++){const a=(-215+i*6.25)*Math.PI/180,r=i%5?214:196;c.lineWidth=i%5?3:7;c.beginPath();c.moveTo(256+r*Math.cos(a),256+r*Math.sin(a));c.lineTo(256+236*Math.cos(a),256+236*Math.sin(a));c.stroke();if(i%10==0)c.fillText([88,93,98,103,108][i/10],256+154*Math.cos(a),256+154*Math.sin(a))}}));
 g.add(en(new T.Mesh(new T.CircleGeometry(.52,56),new T.MeshBasicMaterial({map:cu,toneMapped:false})),.72,.24,.605));g.add(en(new T.Mesh(new T.TorusGeometry(.535,.045,8,64),met('#d8b98a',.18)),.72,.24,.62));
 const ap=new T.Group(),ag=rb(.42,.028,.02,.01,luzm('#ff3b30'));ag.position.x=.2;ap.add(ag);en(ap,.72,.24,.63,0,0,1.25);ap.userData.suelta=1;g.add(ap);g.add(en(new T.Mesh(new T.CylinderGeometry(.07,.07,.06,30),met('#d8b98a')),.72,.24,.65,Math.PI/2));
 for(const q of[.36,.72,1.08]){g.add(en(new T.Mesh(new T.CylinderGeometry(.12,.14,.16,36),met('#d8b98a',.25)),q,-.56,.66,Math.PI/2));g.add(en(rb(.02,.1,.02,.008,neg()),q,-.52,.75))}
 g.add(cil(V(1.2,.95,-.3),V(1.75,2.75,-.6),.025,met()),cil(V(1.2,.95,-.3),V(1.48,1.85,-.45),.04,met()));const b=new T.Mesh(bola,met());b.scale.setScalar(.07);b.position.set(1.75,2.77,-.6);g.add(b);
 const as=new T.Mesh(new T.TorusGeometry(1.05,.06,14,80,Math.PI),mat({r:.5,x:{color:'#4a2c1a'}}));as.scale.y=.42;en(as,-.1,.98,0);g.add(as);for(const q of[-1,1])g.add(en(new T.Mesh(new T.CylinderGeometry(.1,.08,.16,24),neg()),q*1.1,-1.06,.2));
 g.rotation.set(0,-.3,0);g.position.set(0,.78,0);g.scale.setScalar(1.02);junta(g);s.add(g);
 if(x.logo){const f=caratula(x.logo,.85);en(f,-1.32,2.62,-.8,-.05,.35,.1);s.add(f)}
 s.add(polvo(60,pp,[5,6,4],.022));
 return{c:[0,1.7,11],m:[0,.02,0],f:41,nn:[12,22],luz:[50,34,1],
  tic(t,dt){const on=S.x.on&&!E.quieto;if(!on){ap.rotation.z=1.25;ri.children.forEach(o=>o.scale.setScalar(1));return}
   ap.rotation.z=1.25+.09*Math.sin(t*.7)+.03*Math.sin(t*2.3);ri.children.forEach((o,i)=>o.scale.setScalar(1+.035*Math.sin(t*2.2-i*.7)))}}}

corre({mundo,pais,ciudad,aparato},{
 /** el dedo gira el planeta: dx,dy en pixeles */
 gira(dx,dy=0){G.tl-=dx*.32;G.lon=G.tl;G.tla=cl(G.tla+dy*.004,-.5,.9);G.lat=G.tla;pide(200)},
 /** al soltar: el pais con emisoras mas cercano al centro; el planeta se acomoda y se devuelve {c:codigo} (o null) */
 suelta(){const cc=LC,lista=(cc.length?cc.map(a=>a[0]):Object.keys(PA)).filter(c=>PA[c]);let mejor=null,md=45;const la=G.lat/D2R;
  for(const c of lista){const p=PA[c].c,a=(p[0]-G.lon)*D2R*Math.cos(p[1]*D2R),b=(p[1]-la)*D2R,d=Math.hypot(a,b)/D2R;if(d<md){md=d;mejor=c}}
  if(!mejor)return null;S.x.sel=mejor;centro(mejor);pide(900);return{c:mejor}},
 /** el dedo toco el planeta (fracciones 0..1): elige ese pais y devuelve {c:codigo}, o null si toco fuera o el mar */
 elige(fx,fy){if(S.n!='mundo'||!BO)return null;const r=new T.Raycaster;r.setFromCamera(new T.Vector2(fx*2-1,1-fy*2),cam);BO.updateWorldMatrix(true,false);const h=r.intersectObject(BO)[0];if(!h)return null;const v=BO.parent.worldToLocal(h.point.clone()),c=paisEn(angDif(0,Math.atan2(v.x,v.z)/D2R+L0),Math.asin(cl(v.y/R0,-1,1))/D2R);if(!c)return null;S.x.sel=c;centro(c);pide(900);return{c}},
 /** pone el planeta mirando a un pais */
 ir(c,ya=false){if(!PA[c])return false;S.x.sel=c;centro(c);if(ya){G.lon=G.tl;G.lat=G.tla}pide(900);return true},
 tiene(c){return!!PA[c]},
 /** que antena esta elegida (0..n-1) */
 ant(i){G.ant=i;pide(300)},
 /** el dedo toco la pantalla (fracciones 0..1): devuelve la antena mas cercana, o -1 */
 toca(fx,fy){let m=-1,md=56;AN.forEach((p,i)=>{const v=p.clone().project(cam),dd=Math.hypot((v.x*.5+.5)*E.W-fx*E.W,(-v.y*.5+.5)*E.H-fy*E.H);if(dd<md){md=dd;m=i}});return m},
 /** suena o no suena: mueve la aguja y los aros del aparato */
 suena(b){S.x.on=!!b;pide(300)}});

// Dezzy: piezas que comparten los modos nuevos del 3D (radio, podcast, audiolibro, epocas, stats, locutor, dispositivos).
// Aceptan los mismos parametros que los bocetos (design/e102/kit.mjs), pero con la luz horneada y barata de motor.js.
import{T,V,TAU,UP,E,API,PAR,mat as luzMat,copias,bola,gris,polvo,pal,colores,GRISES,ambiente,portada,funda,lienzo,disco,parada,camara,pinta,arranca,pide,olvida,cl,su,mx,$,CALMA}from'./motor.js';
import{RoundedBoxGeometry}from'three/addons/geometries/RoundedBoxGeometry.js';
import{mergeGeometries}from'three/addons/utils/BufferGeometryUtils.js';
try{await document.fonts.load('800 40px Letra')}catch(e){}
export const osc=()=>E.th!='c',NB=()=>E.th=='c'?T.NormalBlending:T.AdditiveBlending;
/** material como el de los bocetos: mat({r,vc,x:{color,map,metalness,transparent,opacity,side}}) */
export const mat=(o={})=>{const x=o.x||{},m=luzMat({c:x.color,vc:o.vc,met:(x.metalness||0)>.5,br:cl(1.25-1.6*(o.r??.26),0,1.2),map:x.map,op:x.transparent?x.opacity??1:null,lado:x.side});m.userData.junta=!x.map&&!x.transparent&&!o.vc?`${(x.metalness||0)>.5}/${x.side??0}/${(o.r??.26).toFixed(1)}`:null;return m};
export const met=(c='#d5d7dc',r=.22)=>mat({r,x:{color:c,metalness:.92}}),neg=()=>mat({r:.35,x:{color:'#1a1a1e'}}),roj=()=>mat({r:.28,x:{color:'#e2402d'}});
/** material que brilla solo (focos, aros, hilos de luz) */
export const luzm=(c)=>new T.MeshBasicMaterial({color:c});
export const vid=(o={})=>mat({r:.06,x:{color:o.c||'#fff',transparent:true,opacity:o.o??.24,side:T.DoubleSide}});
let sv;export const suave=()=>sv||=lienzo(128,128,x=>{const g=x.createRadialGradient(64,64,0,64,64,64);g.addColorStop(0,'#fff');g.addColorStop(.35,'rgba(255,255,255,.45)');g.addColorStop(1,'rgba(255,255,255,0)');x.fillStyle=g;x.fillRect(0,0,128,128)});
/** resplandor. Caros si tapan media pantalla: uno o dos por escena */
export const halo=(c,s,o=.6,h=s)=>{const p=new T.Sprite(new T.SpriteMaterial({map:suave(),color:c,transparent:true,opacity:o*(E.th=='c'?.55:1),blending:NB(),depthWrite:false,fog:false}));p.scale.set(s,h,1);return p};
export const rb=(a,b,c,r,m)=>new T.Mesh(new RoundedBoxGeometry(a,b,c,r<.035?1:2,Math.min(r,a/2.01,b/2.01,c/2.01)),m);
export const cil=(p,q,r,m,r2=r,n=20)=>{const v=q.clone().sub(p),o=new T.Mesh(new T.CylinderGeometry(r2,r,v.length(),n),m);o.position.copy(p).addScaledVector(v,.5);o.quaternion.setFromUnitVectors(UP,v.normalize());return o};
export const en=(o,x,y,z,rx=0,ry=0,rz=0)=>{o.position.set(x,y,z);o.rotation.set(rx,ry,rz);return o};
export const plano=(w,h,m)=>new T.Mesh(new T.PlaneGeometry(w,h),m);
export const aro=(r0,r1,m,y=0,n=96)=>{const o=new T.Mesh(new T.RingGeometry(r0,r1,n,1),m);o.rotation.x=-Math.PI/2;o.position.y=y;return o};
export const cable=(p,r,m,n=60)=>new T.Mesh(new T.TubeGeometry(new T.CatmullRomCurve3(p),n,r,8),m);
export const onda=(i,k=1)=>.12+.88*Math.abs(Math.sin(i*.37*k)*Math.sin(i*.113+1)*.7+Math.sin(i*1.7)*.3);
export const piso=(s,c,y=0,r=9)=>{// el suelo se deshace hacia la orilla: sin linea de horizonte ni corte en los resplandores de atras
 const G=new T.RingGeometry(.01,r,72,8),q=G.attributes.position,k=new Float32Array(q.count*4);for(let i=0;i<q.count;i++){k.fill(1,i*4,i*4+3);k[i*4+3]=1-su((Math.hypot(q.getX(i),q.getY(i))/r-.3)/.55)}G.setAttribute('color',new T.BufferAttribute(k,4));
 const f=new T.Mesh(G,new T.MeshBasicMaterial({color:E.th=='c'?'#eceef2':E.th=='t'?'#141d29':'#0b0b0e',vertexColors:true,transparent:true,opacity:E.th=='t'?.5:1,depthWrite:false,fog:false}));f.rotation.x=-Math.PI/2;f.position.y=y;f.renderOrder=-2;s.add(f);const h=plano(r*1.5,r*1.5,new T.MeshBasicMaterial({map:suave(),color:c,transparent:true,opacity:E.th=='c'?.4:.5,blending:NB(),depthWrite:false}));h.rotation.x=-Math.PI/2;h.position.y=y+.01;h.renderOrder=-1;s.add(h)};
/** muchas barritas en un dibujo: f(i,objeto) lo coloca y devuelve su color. Para moverlas: m.pon(f) */
export const barras=(n,f,geo,m)=>{const M=new T.InstancedMesh(geo,m||mat({r:.3}),n),q=new T.Object3D(),c=new T.Color();M.frustumCulled=false;M.pon=g=>{for(let i=0;i<n;i++){q.position.set(0,0,0);q.rotation.set(0,0,0);q.scale.set(1,1,1);const k=g(i,q);q.updateMatrix();M.setMatrixAt(i,q.matrix);if(k)M.setColorAt(i,c.set(k))}M.instanceMatrix.needsUpdate=true;if(M.instanceColor)M.instanceColor.needsUpdate=true};M.pon(f);return M};
export const malla=(a,b,q=22,w=256)=>{const t=lienzo(w,w,x=>{x.fillStyle=a;x.fillRect(0,0,w,w);x.fillStyle=b;for(let j=0;j*q<w;j++)for(let i=0;i*q<w;i++){x.beginPath();x.arc(i*q+(j%2)*q/2+q/4,j*q+q/4,q*.3,0,7);x.fill()}});t.wrapS=t.wrapT=T.RepeatWrapping;t.minFilter=T.LinearMipmapLinearFilter;return t};
/** texto dentro del 3D (solo nombres propios o textos que ya mando la app traducidos) */
export const letra=(t,o={})=>{const W=o.w||512,H=o.h||128;return lienzo(W,H,x=>{let z=o.s||76;do{x.font=`800 ${z}px Letra`;z-=4}while(x.measureText(t).width>W*.96&&z>16);x.textAlign='center';x.textBaseline='middle';x.fillStyle=o.c||'#fff';x.fillText(t,W/2,H/2)})};
/** portada de pie; se pinta sola cuando llega la imagen */
export const caratula=(id,s=1.4,k=1,px=320)=>{const f=funda();f.scale.setScalar(s);f.tono(k);if(id)portada(id,px,t=>{f.pinta(t);pide()});return f};
/** imagen plana (portada, retrato del DJ) */
export const foto=(id,w,h=w,px=320,o={})=>{const m=new T.MeshBasicMaterial({color:gris(),transparent:true,toneMapped:false,fog:false,...o}),p=plano(w,h,m);if(id)portada(id,px,t=>{m.map=t;m.color.set(o.color||'#fff');m.needsUpdate=true;pide()});return p};
/** vinilo con su portada en la etiqueta; col=true lo pinta de los colores de la portada */
export const vinilo=(r,id,o={})=>{const g=new T.Group();if(o.col&&id)portada(id,320,t=>{const c=lienzo(256,256,x=>{x.filter='blur(26px) saturate(1.7)';x.translate(128,128);x.rotate(1.1);x.drawImage(t.image,-190,-190,380,380)});g.add(disco(r*.33,r*.985,{map:c}));pide()});else g.add(disco(r*.33,r*.985));
 const b=new T.Mesh(new T.TorusGeometry(r*.985,r*.012,8,96),neg());b.rotation.x=Math.PI/2;g.add(b);const m=new T.MeshBasicMaterial({color:gris(),toneMapped:false,side:T.DoubleSide}),e=new T.Mesh(new T.CircleGeometry(r*.33,64),m);e.rotation.x=-Math.PI/2;e.position.y=.012;if(id)portada(id,320,t=>{m.map=t;m.color.set('#fff');m.needsUpdate=true;pide()});g.add(e);return g};
/** todo en gris para la carga (esqueleto) */
export const todoGris=g=>{g.traverse(o=>{if(o.isSprite){o.visible=false;return}if(!o.isMesh)return;const l=.75+.5*(((o.id*37)%10)/10);o.material=mat({r:.5,x:{color:gris().multiplyScalar(E.th=='c'?Math.min(1.1,l+.1):l),side:T.DoubleSide}})});return g};
/** funde las piezas quietas de un grupo en uno o dos dibujos. Llamala al final de cada grupo que no se deforma: es lo que mas ahorra */
export function junta(g){g.updateMatrixWorld(true);const inv=g.matrixWorld.clone().invert(),L=new Map(),q=[];g.traverse(o=>{if(!o.isMesh||o.isInstancedMesh||Array.isArray(o.material)||o.userData.suelta||!o.material.userData.junta)return;const k=o.material.userData.junta;let G=o.geometry.clone();for(const a of Object.keys(G.attributes))if(a!='position'&&a!='normal')G.deleteAttribute(a);if(G.index)G=G.toNonIndexed();G.morphAttributes={};const mw=inv.clone().multiply(o.matrixWorld);G.applyMatrix4(mw);if(mw.determinant()<0){const p=G.attributes.position.array,n=G.attributes.normal.array;for(let i=0;i<p.length;i+=9)for(let j=0;j<3;j++){[p[i+j],p[i+3+j]]=[p[i+3+j],p[i+j]];[n[i+j],n[i+3+j]]=[n[i+3+j],n[i+j]]}}
  const n=G.attributes.position.count,c=new Float32Array(n*3),k0=o.material.color;for(let i=0;i<n;i++)c.set([k0.r,k0.g,k0.b],i*3);G.setAttribute('color',new T.BufferAttribute(c,3));(L.get(k)||L.set(k,{g:[],m:o.material}).get(k)).g.push(G);q.push(o)});
 for(const o of q)if(o.children.length){o.geometry=new T.BufferGeometry();o.visible=true}else o.removeFromParent();
 for(const{g:l,m}of L.values()){const n=m.clone(),[me,la,r]=m.userData.junta.split('/');const w=mat({vc:1,r:+r,x:{side:+la,metalness:me=='true'?1:0}});n.dispose();const o=new T.Mesh(mergeGeometries(l),w);l.forEach(x=>x.dispose());g.add(o)}return g}
// ---- aparatos ----
export function microf(o={}){const g=new T.Group(),re=malla('#e9ebf0','#26262b',26);re.repeat.set(5,3);const c=new T.Mesh(new T.CapsuleGeometry(.5,.55,10,32),mat({r:.3,x:{map:re,metalness:.85}}));c.position.y=.62;c.scale.z=.86;g.add(c);const b=new T.Mesh(new T.TorusGeometry(.505,.05,10,48),met('#c8a06a'));b.rotation.x=Math.PI/2;b.scale.y=.86;b.position.y=.28;g.add(b);
 g.add(cil(V(0,-1.15,0),V(0,.24,0),.47,neg(),.49,32));for(const y of[-.95,-.25]){const a=new T.Mesh(new T.TorusGeometry(.49,.018,6,48),met());a.rotation.x=Math.PI/2;a.position.y=y;g.add(a)}
 g.add(en(new T.Mesh(new T.CapsuleGeometry(.035,.12,4,8),luzm(o.c||'#ff3b30')),0,-.52,.49,0,0,Math.PI/2));
 for(const y of[-.12,-1.02]){const a=new T.Mesh(new T.TorusGeometry(.86,.035,8,48),met('#9a9ca3'));a.rotation.x=Math.PI/2;a.position.y=y;g.add(a);for(let i=0;i<8;i++){const q=i/8*TAU;g.add(cil(V(.47*Math.cos(q),y+(i%2?.12:-.12),.47*Math.sin(q)),V(.86*Math.cos(q),y,.86*Math.sin(q)),.012,mat({r:.6,x:{color:'#cc3333'}}),.012,6))}}
 for(const q of[.8,2.4,4,5.5])g.add(cil(V(.86*Math.cos(q),-.12,.86*Math.sin(q)),V(.86*Math.cos(q),-1.02,.86*Math.sin(q)),.025,met('#9a9ca3'),.025,8));return junta(g)}
export function telefono(id,h=2.4){const g=new T.Group(),w=h*.48;g.add(rb(w,h,.12,.17,met('#55565c')));const v=rb(w*.95,h*.975,.02,.15,mat({r:.1,x:{color:'#050506'}}));v.position.z=.056;g.add(v);junta(g);if(id){g.add(en(foto(id,w*.74),0,h*.12,.072));for(let i=0;i<3;i++)g.add(en(plano(w*(i?.5-.12*i:.6),.045,new T.MeshBasicMaterial({color:'#fff'})),-w*.08*(i?1.6:.8),-h*.12-i*.11,.075))}return g}
export function tele(id,w=4,nombre=''){const g=new T.Group(),h=w*.58;g.add(rb(w,h,.12,.06,met('#2b2c31')));for(const q of[-1,1])g.add(cil(V(q*w*.3,-h/2,0),V(q*w*.36,-h/2-.35,.3),.035,met('#88898f')),cil(V(q*w*.3,-h/2,0),V(q*w*.36,-h/2-.35,-.3),.035,met('#88898f')));junta(g);g.add(en(plano(w*.975,h*.955,new T.MeshBasicMaterial({color:id?'#26262c':'#08080a'})),0,0,.0615));if(id){g.add(en(foto(id,h*.56),-w*.21,.02,.07));if(nombre)g.add(en(plano(w*.42,w*.105,new T.MeshBasicMaterial({map:letra(nombre),transparent:true,toneMapped:false})),w*.205,.12,.071));g.add(en(plano(w*.36,.035,new T.MeshBasicMaterial({color:'#8b8b90'})),w*.2,-.2,.071),en(plano(w*.15,.035,new T.MeshBasicMaterial({color:'#fff'})),w*.095,-.2,.074))}return g}
export function bocina(c='#ddd',h=2.1,l='#fff'){const g=new T.Group(),t=malla('#d9d4cc','#8d877d',16);t.repeat.set(7,4);g.add(new T.Mesh(new T.CapsuleGeometry(.72,h-1.44,12,40),mat({r:.9,x:{map:t,color:c}})));const a=new T.Mesh(new T.TorusGeometry(.4,.035,8,48),luzm(l));a.rotation.x=Math.PI/2;a.position.y=h/2-.1;g.add(a);const d=new T.Mesh(new T.CylinderGeometry(.6,.66,.12,40),neg());d.position.y=-h/2+.05;g.add(d);return g}
export function laptop(id,w=3){const g=new T.Group();g.add(rb(w,.12,w*.66,.05,met('#c3c5cb')));g.add(en(rb(w*.86,.01,w*.28,.004,mat({r:.8,x:{color:'#1a1a1d'}})),0,.062,-.12));for(let j=0;j<4;j++)for(let i=0;i<12;i++)g.add(en(new T.Mesh(new T.BoxGeometry(w*.06,.02,w*.055),mat({r:.6,x:{color:'#303036'}})),(i-5.5)*w*.07,.07,-.12+(j-1.5)*w*.066));const p=new T.Group();p.add(en(rb(w,w*.63,.07,.05,met('#c3c5cb')),0,w*.315,0));p.add(en(plano(w*.95,w*.575,new T.MeshBasicMaterial({color:id?'#26262c':'#08080a'})),0,w*.315,.037));if(id)p.add(en(foto(id,w*.3),0,w*.33,.042));p.position.set(0,.05,-w*.33);p.rotation.x=-.28;g.add(p);return junta(g)}
export function audif(c='#e8e6e1'){const g=new T.Group(),m=()=>mat({r:.4,x:{color:c}}),a=new T.Mesh(new T.TorusGeometry(.92,.09,12,48,Math.PI),m());a.scale.y=1.12;g.add(a);for(const l of[-1,1]){const b=new T.Mesh(new T.CapsuleGeometry(.4,.26,8,28),m());en(b,l*.96,-.22,0);b.scale.x=.42;g.add(b);const p=new T.Mesh(new T.TorusGeometry(.3,.13,10,28),neg());en(p,l*.8,-.22,0,0,Math.PI/2,0);p.scale.y=1.25;g.add(p)}return junta(g)}
// ---- el ciclo comun: una escena a la vez, con entrada suave ----
/** estado: n escena, x sus datos, pp colores [9][2], carga (dibujar en gris), p dedo o avance que manda la app */
export const S={n:null,x:{},cols:GRISES,get pp(){return S.cols.pp},carga:true,p:0,v:0,al:1,sale:null,id:null};
/** ES={nombre(s,x){...return{c:[camara],m:[mira],f:lente,nn:[niebla],luz:[x%,y%,fuerza],tic(t,dt),mueve(p)}}}; mas=funciones extra para la app.
 *  Con fija:true la escena no gasta nada mientras nadie la toque.
 *  La app llama V.cancion(id) para los colores, V.va('escena',{datos}) para cambiar y V.p(numero) mientras se desliza. */
export function corre(ES,mas={}){const li=$('c');for(const n in ES)PAR[n]=s=>{const e=ES[n](s,S.x);if(S.carga&&!e.sinGris)todoGris(s);return e};
 const luz=()=>{const e=S.n&&parada(S.n);ambiente(S.cols.pp,...(e?.luz||[50,30]))};
 Object.assign(API,{cancion(id){portada(id,320,t=>{t.userData.uso=1;S.id=id;S.cols=t.userData.cols||=colores(t.image);S.carga=false;olvida();if(S.n)luz();pide(700)})},
  /** colores fijos sin portada: 'r,g,b' x 2 */
  tinta(a,b=a){const f=c=>{const v=c.split(',').map(Number);return[...Array(9)].map((_,i)=>v.map(k=>Math.round(cl(k*(.55+.1*i),0,255))))};S.cols={pp:[f(a),f(b)],px:null};S.carga=false;olvida();if(S.n)luz();pide(700)},
  gris(){S.carga=true;S.cols=GRISES;olvida();pide(300)},
  va(n,x={}){if(!ES[n])return;const igual=S.n==n;S.sale=null;if(!S.n||igual||E.quieto){if(igual)olvida(n);S.n=n;S.x=x;S.al=igual?1:0;luz()}else S.sale={n,x};pide(900)},
  p(x){S.v=x-S.p;S.p=x;pide(180)},...mas});
 const tm=API.tema;API.tema=t=>{tm(t);sv=null;if(S.n)luz()};
 arranca((t,dt)=>{if(S.sale){S.al-=dt*5;if(S.al<=0){olvida(S.n);S.n=S.sale.n;S.x=S.sale.x;S.sale=null;S.al=0;luz();pide(600)}}else if(S.al<1)S.al=Math.min(1,E.quieto?1:S.al+dt*3);if(S.sale||S.al<1)pide(120);
  const e=S.n&&parada(S.n);li.style.opacity=su(S.al);CALMA.fija=!!e?.fija&&!S.sale&&S.al>=1;if(!e)return;e.mueve?.(S.p);e.tic?.(E.quieto?0:t,E.quieto?0:dt);const z=S.sale?-.12*(1-su(S.al)):.1*(1-su(S.al));camara(e,e.d||0,z);pinta(e)})}

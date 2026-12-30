'use strict';
const $=s=>document.querySelector(s), all=s=>Array.from(document.querySelectorAll(s));
const page=document.body.dataset.page;
let day=false;
function scene(canvas){
 const w=canvas.width=720,h=canvas.height=240,c=canvas.getContext('2d');
 const sky=c.createLinearGradient(0,0,0,h);
 (day?['#589bd4','#ffdbb2','#9ecbca']:['#171b40','#825f9e','#f6a89d']).forEach((v,i)=>sky.addColorStop(i/2,v));
 c.fillStyle=sky;c.fillRect(0,0,w,h);
 let seed=193;const rnd=()=> (seed=seed*16807%2147483647)/2147483647;
 for(let i=0;i<150;i++){c.fillStyle=day?'#ffffff16':'#fff9';c.fillRect(rnd()*w,rnd()*120,1.4,1.4*h*canvas.clientWidth/(w*canvas.clientHeight))}
 c.fillStyle='#fff0ce';c.beginPath();c.ellipse(615,38,Math.min(44,16*w*canvas.clientHeight/(h*canvas.clientWidth)),Math.min(16,44*h*canvas.clientWidth/(w*canvas.clientHeight)),0,0,Math.PI*2);c.fill();
 (day?['#87aaba','#507d88','#295566','#173b40']:['#6a5789','#433d69','#282c50','#131d36']).forEach((color,i)=>{
 c.fillStyle=color;
 for(let x=0;x<w;x+=6){let y=Math.floor((80+39*i+25*Math.sin(x/80+i)+16*Math.sin(x/36+2*i)+rnd()*5)/5)*5;
 c.fillRect(x,y,6,h);
 if(i>1&&rnd()<.2){let size=12+rnd()*44;for(let j=0;j<6;j++)c.fillRect(x-j*size/15,y-size+j*size/6,3+j*size/7,size/5)}
 }});
}
// Keep each snow bank stable while the absorption value changes.
function frost(panel,width,seed){
 const random=()=> (seed=seed*16807%2147483647)/2147483647;
 const field=Array.from({length:width+120},random);
 function noise(x){
  const i=Math.floor(x),f=x-i;
  return field[i]+(field[i+1]-field[i])*f*f*(3-2*f);
 }
 const edge=[],lip=[];
 for(let u=0;u<=width;u++){
  const taper=Math.min(1,u/4,(width-u)/4);
  const bank=noise(u/16)*.55+noise(u/6+20)*.34+noise(u/2.4+60)*.11;
  const depth=Math.sqrt(Math.max(0,bank-.14))*(.55+6.25*bank)*taper*(2-taper);
  edge.push(u+','+(5.2-depth).toFixed(2));
  lip.push(u+','+(5.2+Math.min(depth,1)*(.35+noise(u/4+80))).toFixed(2));
 }
 const svg='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 '+width+' 7.2" preserveAspectRatio="none"><defs><linearGradient id="ice" x2="0" y2="1"><stop offset=".48" stop-color="white"/><stop offset="1" stop-color="#bad5f5"/></linearGradient></defs><polygon points="'+edge.concat(lip.reverse()).join(' ')+'" fill="url(#ice)"/></svg>';
 panel.style.setProperty('--frost','url("data:image/svg+xml,'+encodeURIComponent(svg)+'")');
}
const paths=['M2 13L5 10L3 8L5 6L7 8L12 2H15V5L9 10L11 12L9 14L7 12L4 15Z','M2 2H14V9L8 15L2 9Z','M3 5L8 3L13 5L15 10L11 15H5L1 10ZM8 4V1H12L10 4Z','M1 4L8 1L15 4V12L8 15L1 12ZM1 4L8 7L15 4M8 7V15','M5 1H11V4H10V6L14 10V14H2V10L6 6V4H5Z','M1 7L4 3L9 1L14 5L15 10L11 14L6 15L1 11Z','M3 1L10 3L14 7L15 11L11 7L8 6L3 15L1 13L6 5L1 4Z','M3 14L6 9L5 6L12 1H15V4L10 11L7 10Z','M1 4H15V12L12 14H4L1 12ZM1 7H15M7 6H9V9H7Z'];
const variants={
 binds:['Строки','Капсулы','Акцент','Пары','Лента'],
 hotbar:['Пиксельные сердца','Мягкие сердца','Отдельные слоты','Капсула','Три группы'],
 keys:['Классика','Круглые','Единый блок','Объёмные','Компактные'],
 effects:['Две панели','Шкалы времени','Плитки','Два раздела','Отдельные строки']
};
const [hint,action]={
 binds:['Нажми на модуль, чтобы переключить его во всех вариантах.','Повторить появление'],
 hotbar:['1–2 с кастомными сердцами, 3–5 без них. Выбери слот мышью или клавишами 1–9.','Следующий слот'],
 keys:['Нажимай WASD, пробел и кнопки мыши. CPS показывает клики за последнюю секунду.','Показать нажатия'],
 effects:['Положительные и негативные эффекты разделены. Таймеры идут в реальном времени.','Сбросить время']
}[page];
$('#hint').textContent=hint;$('#demo').textContent=action;
function binds(){
 const modules=[
 ['FreeLook','ALT','M2 10Q10 -2 18 10Q10 22 2 10ZM8 10a2 2 0 1 0 4 0a2 2 0 1 0 -4 0'],
 ['Zoom','C','M13 13l5 5M2 8a6 6 0 1 0 12 0a6 6 0 1 0 -12 0M5 8h6M8 5v6'],
 ['FullBright','F','M6 10a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M10 1v2M10 17v2M1 10h2M17 10h2M3 3l2 2M15 15l2 2M17 3l-2 2M5 15l-2 2'],
 ['ClickGUI','RSHIFT','M2 5h16M2 10h16M2 15h16M6 3v4M14 8v4M9 13v4']
 ];
 return '<div class="widget binds">'+modules.map(([name,key,path],i)=>
 '<button class="panel bind" aria-pressed="true" data-bind="'+i+'" style="--n:'+i+'"><svg viewBox="0 0 20 20"><path d="'+path+'"/></svg><span>'+name+'</span><kbd>'+key+'</kbd></button>').join('')+'</div>';
}
function hotbar(v){
 const hearts=Array.from({length:10},()=>v===1?'<svg viewBox="0 0 11 10"><path d="M1 0H4V1H5V2H6V1H7V0H10V1H11V5H10V6H9V7H8V8H7V9H6V10H5V9H4V8H3V7H2V6H1V5H0V1H1Z"/><path fill="#ffdddf" d="M2 1H4V2H3V3H2Z"/></svg>':'<b>♥</b>').join('');
 const stats=v>2?'':'<div class="stats '+(v===1?'panel':'')+'"><div class="hearts">'+hearts+'</div><span>27</span><div class="food">◆◆◆◆◆◆◆◆◆◆</div></div>';
 const separate=v===3||v===5;
 return '<div class="widget hotbar">'+stats+'<div class="bar '+(separate?'':'panel')+'"><div class="slots">'+paths.map((d,i)=>
 '<button data-slot="'+i+'" aria-label="Слот '+(i+1)+'" class="slot '+(separate?'panel':'')+'"><svg viewBox="0 0 16 16" fill="#'+['70eef0','be9269','ffdb60','9381cd','ff889d','55e5c3','a9ddff','f66e82','d9984b'][i]+'"><path d="'+d+'"/></svg><small>'+['','','8','64','','16','','32',''][i]+'</small></button>').join('')+'</div></div></div>';
}
function keys(v){
 return '<div class="widget keys '+(v===3?'panel':'')+'">'+['W','A','S','D','LMB','RMB','SPACE'].map((key,i)=>
 '<div class="cap panel '+(i===6?'space':i>=4?'mouse':'')+'" data-key="'+i+'">'+key+(i===6?'<span></span>':i>=4?'<small>0 CPS</small>':'')+'</div>').join('')+'</div>';
}
// Original pixel symbols on an 18-unit grid.
const buffs=[
 ['Скорость II',105,'bceaff','M1 4H7V2H17V5H16V7H14V9H12V11H8V14H5V16H2V12H4V10H8V9H5V7H3V6H1Z','M7 5H14V6H7ZM9 8H12V9H9Z'],
 ['Сила II',68,'ff887b','M1 14H3V12H5V10H3V8H5V7H7V9H9V7H11V5H13V3H17V7H15V9H13V11H11V13H9V15H7V13H6V15H4V17H1Z','M9 10H11V8H13V6H15V4H16V7H14V9H12V11H9Z'],
 ['Отравление',24,'9fe06a','M5 2H13V4H16V13H13V16H5V13H2V4H5ZM4 7V10H8V7ZM10 7V10H14V7ZM7 13V16H8V13ZM10 13V16H11V13Z','M5 4H12V5H5Z'],
 ['Замедление',42,'96accf','M2 10H5V7H8V5H14V7H16V13H14V15H2ZM9 8V12H13V8Z','M2 11H7V12H2ZM9 6H13V7H9Z']
];
function effects(v){
 return '<div class="widget effects '+(v===4?'panel':'')+'">'+['Положительные','Негативные'].map((title,n)=>
 '<div class="pack '+(v<4?'panel':'')+'" style="--tone:'+(n?'#ffa3ae':'#b7ebdb')+'"><div class="group">'+title+'<span>2</span></div>'+
 buffs.slice(n*2,n*2+2).map(([name,duration,color,path,light])=>
 '<div class="fx '+(v===5?'panel':'')+'" data-time="'+duration+'"><svg viewBox="0 0 18 18" shape-rendering="crispEdges"><path fill-rule="evenodd" fill="#'+color+'" stroke="#211932" stroke-width="1" d="'+path+'"/><path fill="#ffffffa0" d="'+light+'"/></svg><span>'+name+'</span><time></time><div class="meter"><b></b></div></div>').join('')+'</div>').join('')+'</div>';
}
const render={binds,hotbar,keys,effects}[page];
$('#grid').innerHTML=variants[page].map((title,i)=>'<article class="v'+(i+1)+'"><div class="scene"><canvas></canvas>'+render(i+1)+'</div><button class="pick" aria-pressed="false"><span class="num">0'+(i+1)+'</span>'+title+'<i></i></button></article>').join('');
const storageKey='workuta-mini-'+page;
function choose(i){
 all('.pick').forEach((el,j)=>{el.setAttribute('aria-pressed',j===i);el.parentElement.classList.toggle('selected',j===i)});
 try{localStorage.setItem(storageKey,i)}catch{}
}
all('.pick').forEach((el,i)=>el.onclick=()=>choose(i));
try{const saved=localStorage.getItem(storageKey);if(saved!==null)choose(+saved)}catch{}
const resize=new ResizeObserver(entries=>entries.forEach(e=>scene(e.target)));
all('canvas').forEach(el=>resize.observe(el));
$('#light').onclick=()=>{day=!day;all('canvas').forEach(scene);$('#light').textContent=day?'Ночной фон':'Дневной фон'};
const snow=new ResizeObserver(entries=>entries.forEach(({target})=>{
 const width=Math.max(12,Math.round(target.offsetWidth/parseFloat(getComputedStyle(target).fontSize)*6));
 frost(target,width,+target.dataset.seed);
}));
all('.panel').forEach((el,i)=>{el.dataset.seed=1011+i*773;snow.observe(el)});
if(page==='binds'){
 all('.bind').forEach(btn=>btn.onclick=()=>all('.bind').filter(b=>b.dataset.bind===btn.dataset.bind).forEach(b=>b.setAttribute('aria-pressed',!b.classList.toggle('off'))));
 $('#demo').onclick=()=>{
  const buttons=all('.bind');
  for(const b of buttons){b.classList.remove('off');b.setAttribute('aria-pressed',true);b.style.animation='none'}
  void document.body.offsetWidth;
  buttons.forEach(b=>b.style.animation='');
 };
}
if(page==='hotbar'){
 let slot=0;
 function select(i){
  slot=i;
  all('.slot').forEach(el=>{el.classList.toggle('on',+el.dataset.slot===i);el.setAttribute('aria-pressed',+el.dataset.slot===i)});
 }
 all('.slot').forEach(el=>el.onclick=()=>select(+el.dataset.slot));
 window.addEventListener('keydown',e=>{if(/^[1-9]$/.test(e.key))select(+e.key-1)});
 $('#demo').onclick=()=>select((slot+1)%9);select(0);
}
if(page==='keys'){
 const codes=['KeyW','KeyA','KeyS','KeyD','Mouse0','Mouse2','Space'];
 const caps=codes.map((_,i)=>all('[data-key="'+i+'"]'));
 const clicks=[[],[]];
 function press(i,on){
  if(i<0)return;
  caps[i].forEach(el=>el.classList.toggle('down',on));
  if(on&&(i===4||i===5))clicks[i-4].push(performance.now());
 }
 setInterval(()=>clicks.forEach((times,i)=>{
  while(times.length&&performance.now()-times[0]>1000)times.shift();
  for(const cap of caps[i+4])cap.querySelector('small').textContent=times.length+' CPS';
 }),80);
 for(const ev of ['keydown','keyup'])window.addEventListener(ev,e=>{
  if(e.code==='Space'&&e.target.matches('button,a'))return;
  if(e.code==='Space')e.preventDefault();
  press(codes.indexOf(e.code),ev==='keydown');
 });
 let timers=[];
 function clear(){timers.forEach(clearTimeout);timers=[];caps.forEach((_,i)=>press(i,false))}
 window.addEventListener('blur',clear);
 $('#grid').oncontextmenu=e=>e.preventDefault();
 $('#grid').onpointerdown=e=>{
  const key=e.target.closest('.cap');
  if(!e.target.closest('.pick'))press(key&&e.button===0?+key.dataset.key:codes.indexOf('Mouse'+e.button),true);
 };
 window.addEventListener('pointerup',()=>caps.forEach((_,i)=>{if(!held.has(i))press(i,false)}));
 const held=new Set();
 window.addEventListener('keydown',e=>held.add(codes.indexOf(e.code)));
 window.addEventListener('keyup',e=>held.delete(codes.indexOf(e.code)));
 window.addEventListener('blur',()=>held.clear());
 $('#demo').onclick=()=>{
  clear();$('#demo').blur();
  [0,3,6,4,4,4,1,5,2].forEach((i,n)=>{
   timers.push(setTimeout(()=>press(i,true),n*240),setTimeout(()=>press(i,false),n*240+(i<4?510:165)));
  });
 };
}
if(page==='effects'){
 let start=Date.now();
 function tick(){
  const elapsed=Math.floor((Date.now()-start)/1000);
  all('.fx').forEach(el=>{
   const duration=+el.dataset.time,left=duration-elapsed%duration;
   el.querySelector('time').textContent=Math.floor(left/60)+':'+String(left%60).padStart(2,'0');
   el.querySelector('.meter b').style.width=left/duration*100+'%';
  });
 }
 $('#demo').onclick=()=>{start=Date.now();tick()};tick();setInterval(tick,1000);
}

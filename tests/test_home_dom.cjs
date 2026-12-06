// npm install --prefix tests && node tests/test_home_dom.cjs
const assert=require('node:assert/strict');
const fs=require('node:fs');const path=require('node:path');
const {JSDOM}=require('jsdom');
const assets=path.join(__dirname,'../app/src/main/assets/home');
const html=fs.readFileSync(path.join(assets,'index.html'),'utf8').replace('<script src="home.js"></script>',()=>'<script>'+fs.readFileSync(path.join(assets,'home.js'),'utf8')+'</script>');
let cases=0;
for(const lang of ['fa','en'])for(const dir of ['rtl','ltr'])for(const theme of ['light','dark']){
 const dom=new JSDOM(html,{url:'https://appassets.androidplatform.net/assets/home/index.html',runScripts:'dangerously',beforeParse(w){w.sent=[];w.RahaHome={postMessage:s=>w.sent.push(JSON.parse(s))}}});
 const w=dom.window,d=w.document;
 w.RahaHomePage.render({lang,dir,theme,favorites:[{title:'<img src=x onerror=evil()>',url:'https://example.com'}],history:Array.from({length:10},(_,i)=>({title:'Visit '+i,url:'https://example.org/'+i}))});
 assert.equal(d.documentElement.dir,dir);
 assert.equal(d.documentElement.lang,lang);
 assert.equal(d.body.classList.contains('light'),theme==='light');
 assert.equal(d.querySelectorAll('#history .card').length,4);
 d.querySelector('#historyMore').click();
 assert.equal(d.querySelectorAll('#history .card').length,10);
 assert.equal(d.querySelectorAll('#favorites img').length,0);
 d.querySelector('.quick button').click();assert.equal(w.sent.at(-1).value,'https://www.google.com');
 d.querySelector('#history .card:last-child').click();assert.equal(w.sent.at(-1).value,'https://example.org/9');
 assert.equal(d.querySelector('#searchButton').textContent,lang==='fa'?'جست‌وجو':'Search');
 d.querySelector('#q').value='Raha';d.querySelector('form').dispatchEvent(new w.Event('submit',{cancelable:true}));assert.equal(w.sent.at(-1).value,'Raha');
 assert.equal(w.sent.at(-1).action,'search');
 dom.window.close();cases++;
}
console.log(`${cases} DOM scenarios passed (language, direction, theme, clicks, history, escaping, search). No visual/device test claimed.`);

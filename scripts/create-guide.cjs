// ConvertFrom-Markdown renders the source. Optional screenshots must be from an isolated, fictional demo.
const fs = require('node:fs')
const path = require('node:path')
const [input,output,screenshots] = process.argv.slice(2)
const dir = screenshots ? path.resolve(screenshots) + path.sep : ''
// PowerShell may percent-encode non-ASCII Markdown links. The guide lives one level above docs.
let body = fs.readFileSync(input, 'utf8').replace(/href="([^"]+\.md)"/g, (link, target) =>
  decodeURIComponent(target) === '若依架构与中间件.md' ? 'href="docs/' + target + '"' : link)
const linked=Array.from(body.matchAll(/<h2 id="([^"]+)">([^<]+)<\/h2>/g), ([_,id,title])=>'<a href="#'+id+'">'+title+'</a>').join('')
const shot=(name,caption)=>!dir || !fs.existsSync(dir+name+'.png') ? '' : '<figure><img alt="'+caption+'" src="data:image/png;base64,'+fs.readFileSync(dir+name+'.png').toString('base64')+'"><figcaption>'+caption+'</figcaption></figure>'
body=body.replace(/<h2 [^>]+>7\./,part=>shot('demo-home','管理员运营看板。示例含住宅、商办和工地三个虚构项目。')+part)
.replace(/<h3 [^>]+>7\.1/,part=>shot('demo-users','管理员打开账户管理，点击新增。')+shot('demo-add','新增账号，选择所属组织，保存后再分配岗位。')+shot('desk','客服工作台只显示获授权的功能。')+part)
.replace(/<h3 [^>]+>7\.2/,part=>shot('before','采购事前审批。填写计划数量和计划单价。')+shot('receive','核对实收货物和退回原因，确认后只更新库存。')+shot('review-evidence','收货付款事后审批。核对计划和实收，确认本次金额。')+part)
.replace(/<h2 [^>]+>8\./,part=>shot('entry-ledger','台账可按条件查询并调整显示列。进入单据再返回时会保留查询条件。')+shot('entry-lines','录入和粘贴多行物资，核对计划合计。')+shot('release-focus','专注模式下收起筛选，扩大台账。')+part)
.replace(/<table>/g,'<div class="table"><table>').replace(/<\/table>/g,'</table></div>')
const page=`<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>先看这里 · XXX物业管理系统安装指南</title>
<style>
*{box-sizing:border-box}body{color:#1d1d1f;margin:0;font:16px/1.88 -apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei UI",sans-serif;overflow-wrap:anywhere}
header{height:62px;display:flex;justify-content:space-between;align-items:center;gap:15px;border-bottom:1px solid #dedee0;padding:0 5vw;font-size:14px;background:#fafafa}
main{display:grid;grid-template-columns:252px minmax(0,800px);max-width:1180px;margin:auto;gap:56px;align-items:start;padding:38px 30px}
aside{position:sticky;top:20px;max-height:94vh;overflow:auto;background:#f6f6f7;border-radius:18px;padding:17px}
aside a,aside b{display:block;font-size:14px;padding:7px 11px;text-decoration:none;line-height:1.6;border-radius:9px}
aside a:hover,aside a:focus-visible{background:#e3e3e5}
a{color:#1c1c1e;text-underline-offset:4px}h1{font-size:30px;line-height:1.4;margin:6px 0 22px;letter-spacing:-.02em}
h2{font-size:24px;border-top:1px solid #ddd;margin:40px 0 18px;padding-top:22px;line-height:1.45}
h3{font-size:18px;margin:28px 0 10px}
pre,code{font-family:Consolas,monospace;font-size:.93em;background:#f5f5f7;border-radius:6px}code{padding:2px 5px}
pre{border-radius:12px;padding:15px 18px;position:relative;overflow:auto;white-space:pre-wrap;font-size:15px;line-height:1.65}
pre:has(button){padding-top:48px}pre code{padding:0}
button{border:1px solid #d5d5d7;border-radius:9px;background:white;padding:7px 13px;color:#202022;cursor:pointer}
button:hover{background:#ededee}pre button{position:absolute;right:10px;top:10px}li{margin:10px 0}ol,ul{padding-left:1.7em}
.table{overflow:auto}table{border-collapse:collapse;width:100%;font-size:15px}td,th{border:1px solid #dedee0;text-align:left;vertical-align:top;padding:10px 14px}
th{background:#f5f5f7}tr>:first-child{width:32%}
p:has(>strong:first-child){border-left:3px solid #252525;padding:12px 18px;background:#f7f7f7}
figure{margin:24px 0}img{width:100%;display:block;border:1px solid #ddd;border-radius:10px;cursor:zoom-in}
figcaption{font-size:14px;color:#57575b;margin-top:7px}dialog{max-width:96vw;padding:12px;border:none;border-radius:14px}dialog::backdrop{background:#0007}
dialog img{max-height:88vh;object-fit:contain;cursor:zoom-out}
@media(max-width:880px){main{display:block;padding:20px}aside{position:static;margin-bottom:24px;max-height:none}h1{font-size:25px}h2{font-size:21px}td,th{padding:8px}header b{font-size:12px}table{font-size:14px}}
@media print{aside,header,button,dialog{display:none}main{display:block;padding:0}pre,figure,tr{break-inside:avoid}h2,h3{break-after:avoid}body{font-size:12px}}
</style></head>
<body><header><b>XXX物业管理系统　·　v3.1.0</b><button type="button" onclick="window.print()">打印 / 保存为 PDF</button></header>
<main><aside><b>安装步骤</b>${linked}</aside><article>${body}</article></main>
<dialog aria-label="截图大图，点击关闭"><img alt="查看大图"></dialog>
<script>
for (const code of document.querySelectorAll('pre code.language-bat, pre code.language-sql')){
 const button=document.createElement('button');button.textContent='复制命令';
 button.onclick=async()=>{
  try{await navigator.clipboard.writeText(code.textContent.trim());button.textContent='已复制'}
  catch{const range=document.createRange();range.selectNodeContents(code);const s=getSelection();s.removeAllRanges();s.addRange(range);button.textContent='按 Ctrl+C 复制'}
  setTimeout(()=>button.textContent='复制命令',2600)
 };
 code.parentNode.prepend(button)
}
const dialog=document.querySelector('dialog');dialog.onclick=()=>dialog.close();
for(const img of document.querySelectorAll('figure img'))img.onclick=()=>{dialog.firstElementChild.src=img.src;dialog.showModal()};
</script></body></html>`
fs.writeFileSync(output,page)

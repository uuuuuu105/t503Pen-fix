package com.penfix.modules.appgen;

import java.util.ArrayList;
import java.util.List;

/**
 * 离线模板：一套通用 CSS + 五种可直接运行的移动端页面。
 * 不引任何外部资源，生成的 HTML 单文件即可打开。
 */
public final class Templates {

    public static final String[] TYPES = {"落地页", "待办清单", "记账本", "倒计时", "计算器"};

    public static final String[] TYPE_HINT = {
            "功能点会变成特性卡片",
            "功能点会变成初始待办",
            "功能点会变成记账分类",
            "用简介当副标题",
            "简洁四则运算"
    };

    private static final String[] FEAT_HINTS = {
            "点开就能用，不用等加载。",
            "所有内容都在一个文件里，发给谁都能打开。",
            "想改文案或配色，直接改源码里的几行字。"
    };

    private Templates() {
    }

    public static String build(int type, String name, String desc, String accent,
                               List<String> points) {
        if (name == null || name.trim().length() == 0) name = "我的应用";
        if (desc == null) desc = "";
        if (accent == null || accent.length() == 0) accent = "#3B82F6";
        if (points == null) points = new ArrayList<String>();

        String body;
        if (type == 1) body = todo(name, desc, points);
        else if (type == 2) body = ledger(name, desc, points);
        else if (type == 3) body = countdown(name, desc);
        else if (type == 4) body = calc(name, desc);
        else body = landing(name, desc, points);

        return "<!DOCTYPE html><html lang='zh-CN'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1,viewport-fit=cover'>"
                + "<meta name='theme-color' content='" + accent + "'>"
                + "<title>" + esc(name) + "</title><style>" + css(accent) + "</style></head>"
                + "<body><div class='wrap'>" + body + "</div></body></html>";
    }

    // ---------------- 模板 ----------------

    private static String landing(String name, String desc, List<String> points) {
        StringBuilder b = new StringBuilder();
        b.append("<header class='hero'>")
                .append("<span class='pill'>").append(points.isEmpty() ? "轻量页面" : (points.size() + " 个亮点")).append("</span>")
                .append("<h1>").append(esc(name)).append("</h1>")
                .append("<p class='lead'>").append(esc(desc.length() == 0
                        ? "把想法变成一个能打开的页面，改文案就能用。" : desc)).append("</p>")
                .append("<a class='btn' href='#feature'>开始了解</a>")
                .append("</header>");

        List<String> list = points.isEmpty()
                ? def("清晰的结构", "打开就知道这是什么、能做什么", "轻量实现", "单文件、无依赖、随处可放", "随时修改", "文案与配色都在源码里")
                : points;
        b.append("<section id='feature' class='grid'>");
        for (int i = 0; i < list.size(); i++) {
            b.append("<div class='card feat'>")
                    .append("<div class='num'>").append(i + 1 < 10 ? "0" + (i + 1) : String.valueOf(i + 1)).append("</div>")
                    .append("<h3>").append(esc(list.get(i))).append("</h3>")
                    .append("<p class='sub'>").append(FEAT_HINTS[i % FEAT_HINTS.length]).append("</p>")
                    .append("</div>");
        }
        b.append("</section>");

        b.append("<section class='card cta'>")
                .append("<h2>准备好了就联系我</h2>")
                .append("<p class='sub'>把这句话改成你的联系方式、二维码或表单链接。</p>")
                .append("<button class='btn' onclick='say()'>复制联系方式</button>")
                .append("</section>")
                .append("<p class='foot'>© ").append(year()).append(" ").append(esc(name)).append("</p>")
                .append("<script>function say(){var t='hello@example.com';"
                        + "if(navigator.clipboard){navigator.clipboard.writeText(t);}"
                        + "alert('联系方式：'+t);}</script>");
        return b.toString();
    }

    private static String todo(String name, String desc, List<String> points) {
        List<String> seed = points.isEmpty()
                ? def("先写下第一件事", "做完打个勾", "试试清除已完成")
                : points;

        StringBuilder js = new StringBuilder();
        js.append("(function(){var K='pfapp_todo';var seed=[");
        for (int i = 0; i < seed.size(); i++) {
            if (i > 0) js.append(",");
            js.append("'").append(jsStr(seed.get(i))).append("'");
        }
        js.append("];var d=null;try{d=JSON.parse(localStorage.getItem(K));}catch(e){}");
        js.append("if(!d||!d.length){d=seed.map(function(s){return {t:s,done:false};});}");
        js.append("var L=document.getElementById('list'),C=document.getElementById('cnt'),I=document.getElementById('t');");
        js.append("function save(){localStorage.setItem(K,JSON.stringify(d));}");
        js.append("function render(){L.innerHTML='';var done=0;");
        js.append("d.forEach(function(it,i){if(it.done)done++;");
        js.append("var li=document.createElement('li');li.className='item'+(it.done?' done':'');");
        js.append("var cb=document.createElement('span');cb.className='cb';cb.textContent=it.done?'✓':'';");
        js.append("cb.onclick=function(){it.done=!it.done;save();render();};");
        js.append("var tx=document.createElement('span');tx.className='tx';tx.textContent=it.t;");
        js.append("tx.onclick=function(){it.done=!it.done;save();render();};");
        js.append("var del=document.createElement('span');del.className='del';del.textContent='×';");
        js.append("del.onclick=function(){d.splice(i,1);save();render();};");
        js.append("li.appendChild(cb);li.appendChild(tx);li.appendChild(del);L.appendChild(li);});");
        js.append("C.textContent=done+' / '+d.length+' 已完成';}");
        js.append("function add(){var v=I.value.trim();if(!v)return;d.unshift({t:v,done:false});I.value='';save();render();}");
        js.append("document.getElementById('add').onclick=add;");
        js.append("I.addEventListener('keydown',function(e){if(e.key==='Enter')add();});");
        js.append("document.getElementById('clear').onclick=function(){d=d.filter(function(x){return !x.done;});save();render();};");
        js.append("render();})();");

        return "<section class='card'>"
                + "<h1>" + esc(name) + "</h1>"
                + "<p class='sub'>" + esc(desc.length() == 0 ? "今天要做的，一件件划掉。" : desc) + "</p>"
                + "<div class='row' style='margin-top:14px'>"
                + "<input id='t' placeholder='要做什么？' autocomplete='off'>"
                + "<button class='btn' id='add'>添加</button></div>"
                + "<ul id='list' class='list'></ul>"
                + "<div class='bar'><span id='cnt' class='sub'>0 / 0 已完成</span>"
                + "<button class='link' id='clear'>清除已完成</button></div>"
                + "</section><script>" + js + "</script>";
    }

    private static String ledger(String name, String desc, List<String> points) {
        List<String> cats = points.isEmpty() ? def("餐饮", "交通", "购物", "其他") : points;

        StringBuilder opts = new StringBuilder();
        for (String c : cats) {
            opts.append("<option>").append(esc(c)).append("</option>");
        }

        StringBuilder js = new StringBuilder();
        js.append("(function(){var K='pfapp_ledger';var d=[];try{d=JSON.parse(localStorage.getItem(K))||[];}catch(e){}");
        js.append("var L=document.getElementById('list'),S=document.getElementById('sum');");
        js.append("function save(){localStorage.setItem(K,JSON.stringify(d));}");
        js.append("function render(){L.innerHTML='';var s=0;");
        js.append("d.forEach(function(it,i){s+=it.a;var li=document.createElement('li');li.className='item';");
        js.append("var tx=document.createElement('span');tx.className='tx';tx.innerHTML='<b>'+it.c+'</b><span class=\\'sub\\'>'+(it.n||'')+'</span>';");
        js.append("var am=document.createElement('span');am.className='amt';am.textContent='-¥'+it.a.toFixed(2);");
        js.append("var del=document.createElement('span');del.className='del';del.textContent='×';");
        js.append("del.onclick=function(){d.splice(i,1);save();render();};");
        js.append("li.appendChild(tx);li.appendChild(am);li.appendChild(del);L.appendChild(li);});");
        js.append("S.textContent='¥'+s.toFixed(2);}");
        js.append("function add(){var a=parseFloat(document.getElementById('amt').value);");
        js.append("if(!a||a<=0){alert('先填金额');return;}");
        js.append("d.unshift({a:a,c:document.getElementById('cat').value,n:document.getElementById('note').value.trim()});");
        js.append("document.getElementById('amt').value='';document.getElementById('note').value='';save();render();}");
        js.append("document.getElementById('add').onclick=add;render();})();");

        return "<section class='card'>"
                + "<h1>" + esc(name) + "</h1>"
                + "<p class='sub'>" + esc(desc.length() == 0 ? "记下每一笔，月底看总数。" : desc) + "</p>"
                + "<div class='total'><span class='sub'>合计支出</span><strong id='sum'>¥0.00</strong></div>"
                + "<div class='row'><input id='amt' type='number' inputmode='decimal' placeholder='金额'>"
                + "<select id='cat'>" + opts + "</select></div>"
                + "<div class='row' style='margin-top:10px'><input id='note' placeholder='备注（可选）'>"
                + "<button class='btn' id='add'>记一笔</button></div>"
                + "<ul id='list' class='list'></ul>"
                + "</section><script>" + js + "</script>";
    }

    private static String countdown(String name, String desc) {
        StringBuilder js = new StringBuilder();
        js.append("(function(){var K='pfapp_countdown';");
        js.append("var t=parseInt(localStorage.getItem(K)||'0',10);");
        js.append("var when=document.getElementById('when');");
        js.append("if(t){var d=new Date(t);var p=function(n){return (n<10?'0':'')+n;};");
        js.append("when.value=d.getFullYear()+'-'+p(d.getMonth()+1)+'-'+p(d.getDate())+'T'+p(d.getHours())+':'+p(d.getMinutes());}");
        js.append("function tick(){var box=document.getElementById('clk');");
        js.append("if(!t){box.innerHTML='<span class=\\'sub\\'>先设定一个目标时间</span>';return;}");
        js.append("var ms=t-Date.now();var passed=ms<0;ms=Math.abs(ms);");
        js.append("var d=Math.floor(ms/86400000),h=Math.floor(ms%86400000/3600000),m=Math.floor(ms%3600000/60000),s=Math.floor(ms%60000/1000);");
        js.append("box.innerHTML='<div class=\\'unit\\'><b>'+d+'</b><span>天</span></div>'");
        js.append("+'<div class=\\'unit\\'><b>'+h+'</b><span>时</span></div>'");
        js.append("+'<div class=\\'unit\\'><b>'+m+'</b><span>分</span></div>'");
        js.append("+'<div class=\\'unit\\'><b>'+s+'</b><span>秒</span></div>'");
        js.append("+'<p class=\\'sub\\' style=\\'width:100%;margin:6px 0 0\\'>'+(passed?'已经过去':'还剩')+'</p>';}");
        js.append("document.getElementById('set').onclick=function(){if(!when.value)return;");
        js.append("t=new Date(when.value).getTime();localStorage.setItem(K,String(t));tick();};");
        js.append("setInterval(tick,1000);tick();})();");

        return "<section class='card center'>"
                + "<h1>" + esc(name) + "</h1>"
                + "<p class='sub'>" + esc(desc.length() == 0 ? "给重要的事留一个倒计时。" : desc) + "</p>"
                + "<div id='clk' class='clock'></div>"
                + "<input id='when' type='datetime-local' style='margin-top:16px'>"
                + "<button class='btn' id='set' style='margin-top:12px;width:100%'>设定目标</button>"
                + "</section><script>" + js + "</script>";
    }

    private static String calc(String name, String desc) {
        String[] keys = {"C", "±", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ".", "←", "="};
        StringBuilder kb = new StringBuilder();
        for (String k : keys) {
            String cls = "key";
            if ("÷×−+=".contains(k)) cls = "key op";
            if ("C±%".contains(k) || "←".equals(k)) cls = "key fn";
            kb.append("<button class='").append(cls).append("' data-k='").append(k).append("'>").append(k).append("</button>");
        }

        String js = "(function(){var cur='0',prev=null,op=null,fresh=true;"
                + "var S=document.getElementById('scr');"
                + "function show(){S.textContent=cur.length>12?parseFloat(cur).toPrecision(10):cur;}"
                + "function calc(a,b,o){a=parseFloat(a);b=parseFloat(b);"
                + "if(o==='+')return a+b;if(o==='−')return a-b;if(o==='×')return a*b;"
                + "if(o==='÷')return b===0?NaN:a/b;return b;}"
                + "document.querySelectorAll('.key').forEach(function(b){b.onclick=function(){"
                + "var k=b.getAttribute('data-k');"
                + "if(k>='0'&&k<='9'){cur=(fresh||cur==='0')?k:cur+k;fresh=false;}"
                + "else if(k==='.'){if(fresh){cur='0.';fresh=false;}else if(cur.indexOf('.')<0)cur+='.';}"
                + "else if(k==='C'){cur='0';prev=null;op=null;fresh=true;}"
                + "else if(k==='←'){cur=cur.length>1?cur.slice(0,-1):'0';}"
                + "else if(k==='±'){cur=cur.charAt(0)==='-'?cur.slice(1):'-'+cur;}"
                + "else if(k==='%'){cur=String(parseFloat(cur)/100);}"
                + "else if(k==='='){if(op!==null){var r=calc(prev,cur,op);cur=isNaN(r)?'错误':String(Math.round(r*1e10)/1e10);prev=null;op=null;fresh=true;}}"
                + "else{if(op!==null&&!fresh){var r2=calc(prev,cur,op);cur=isNaN(r2)?'错误':String(r2);}"
                + "prev=cur;op=k;fresh=true;}"
                + "show();};});show();})();";

        return "<section class='card'>"
                + "<h1>" + esc(name) + "</h1>"
                + "<p class='sub'>" + esc(desc.length() == 0 ? "够用就好的四则运算。" : desc) + "</p>"
                + "<div class='calc'><div id='scr' class='scr'>0</div>"
                + "<div class='keys'>" + kb + "</div></div>"
                + "</section><script>" + js + "</script>";
    }

    // ---------------- 公共 ----------------

    private static String css(String accent) {
        return ":root{--a:" + accent + ";--bg:#F5F7FB;--card:#FFFFFF;--fg:#0F172A;"
                + "--sub:#64748B;--line:#E4EAF2;--soft:#EEF2F8}"
                + "@media(prefers-color-scheme:dark){:root{--bg:#0A0F16;--card:#141C26;"
                + "--fg:#E9EFF7;--sub:#94A3B8;--line:#243040;--soft:#1B2430}}"
                + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}"
                + "html,body{margin:0;padding:0}"
                + "body{background:var(--bg);color:var(--fg);"
                + "font:16px/1.6 -apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'PingFang SC','Microsoft YaHei',sans-serif}"
                + ".wrap{max-width:760px;margin:0 auto;padding:22px 16px 46px}"
                + "h1{font-size:28px;line-height:1.2;margin:0 0 8px;letter-spacing:-.4px}"
                + "h2{font-size:19px;margin:0 0 8px}"
                + "h3{font-size:15px;margin:0 0 4px}"
                + "p{margin:0 0 10px}"
                + ".sub{color:var(--sub);font-size:13px;margin:0}"
                + ".card{background:var(--card);border:1px solid var(--line);border-radius:18px;padding:18px;margin:14px 0}"
                + ".btn{display:inline-flex;align-items:center;justify-content:center;background:var(--a);color:#fff;"
                + "border:0;border-radius:12px;padding:12px 20px;font:600 15px/1 inherit;text-decoration:none;cursor:pointer}"
                + ".btn:active{transform:scale(.98)}"
                + "input,select{font:inherit;color:var(--fg);background:var(--soft);border:1px solid var(--line);"
                + "border-radius:12px;padding:12px 14px;outline:none;width:100%}"
                + "input:focus,select:focus{border-color:var(--a)}"
                + ".row{display:flex;gap:10px;align-items:center}.row>*{flex:1}.row>.btn{flex:0 0 auto}"
                + ".hero{background:var(--a);color:#fff;border-radius:22px;padding:30px 22px 26px;margin-bottom:6px}"
                + ".hero h1{color:#fff;font-size:32px}.hero .lead{color:rgba(255,255,255,.86);font-size:15px;margin:8px 0 18px}"
                + ".hero .btn{background:#fff;color:var(--a)}"
                + ".pill{display:inline-block;background:rgba(255,255,255,.18);color:#fff;font-size:12px;"
                + "padding:5px 10px;border-radius:999px;margin-bottom:14px}"
                + ".grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:12px;margin:14px 0}"
                + ".grid .feat:last-child:nth-child(odd){grid-column:1/-1}"
                + ".feat{margin:0}.num{font-size:12px;font-weight:700;color:var(--a);letter-spacing:1px;margin-bottom:8px}"
                + ".cta{text-align:center}.cta .btn{margin-top:8px}"
                + ".foot{text-align:center;color:var(--sub);font-size:12px;margin-top:18px}"
                + ".list{list-style:none;margin:8px 0 0;padding:0}"
                + ".item{display:flex;align-items:center;gap:12px;padding:13px 2px;border-bottom:1px solid var(--line)}"
                + ".item:last-child{border-bottom:0}"
                + ".cb{width:22px;height:22px;flex:0 0 22px;border-radius:7px;border:1.5px solid var(--line);"
                + "display:flex;align-items:center;justify-content:center;font-size:13px;color:#fff}"
                + ".item.done .cb{background:var(--a);border-color:var(--a)}"
                + ".item.done .tx{text-decoration:line-through;color:var(--sub)}"
                + ".tx{flex:1;display:flex;flex-direction:column;gap:2px;font-size:15px}"
                + ".del{color:var(--sub);font-size:20px;padding:0 6px}"
                + ".bar{display:flex;justify-content:space-between;align-items:center;margin-top:14px}"
                + ".link{background:none;border:0;color:var(--a);font:13px inherit;padding:6px}"
                + ".total{background:var(--soft);border-radius:14px;padding:14px 16px;margin:14px 0;"
                + "display:flex;justify-content:space-between;align-items:baseline}"
                + ".total strong{font-size:26px;letter-spacing:-.5px}"
                + ".amt{color:#E5484D;font-weight:600;font-size:14px}"
                + ".center{text-align:center}"
                + ".clock{display:flex;flex-wrap:wrap;gap:8px;justify-content:center;margin-top:18px}"
                + ".unit{flex:1 1 64px;background:var(--soft);border-radius:14px;padding:12px 6px}"
                + ".unit b{display:block;font-size:24px;letter-spacing:-.5px}"
                + ".unit span{font-size:11px;color:var(--sub)}"
                + ".calc{margin-top:14px}"
                + ".scr{background:var(--soft);border-radius:14px;padding:18px 16px;font-size:34px;"
                + "text-align:right;letter-spacing:-1px;overflow:hidden;white-space:nowrap}"
                + ".keys{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin-top:10px}"
                + ".key{border:0;border-radius:13px;padding:16px 0;font:600 18px/1 inherit;background:var(--soft);color:var(--fg)}"
                + ".key.op{background:var(--a);color:#fff}.key.fn{color:var(--a)}"
                + ".key:active{opacity:.7}";
    }

    private static List<String> def(String... v) {
        List<String> l = new ArrayList<String>();
        for (String s : v) l.add(s);
        return l;
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    static String jsStr(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ");
    }

    private static String year() {
        return String.valueOf(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR));
    }
}

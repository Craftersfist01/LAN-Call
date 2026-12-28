"use strict";
(function () {
  var $ = function(id){return document.getElementById(id);};
  var peers = [], selected = "", view = "chat", calling = false, started = 0, pendingCall = false;
  var muted = false, deafened = false, filter = true, ptt = false, pressed = false, threshold = 1.8;
  var history = [], transfers = {}, unread = {}, activityTimers = {}, drafts = {}, avatar = "", ready = false;
  var historyKey = "lan_call_conversations_v2";
  var lastPeerSignature = "";
  var stateLabels = {sending:"Wird gesendet",queued:"Vorgemerkt",pending:"Gesendet · Bestätigung offen",sent:"Gesendet · Broadcast",delivered:"Zugestellt",failed:"Nicht gesendet"};
  function bridge(){return window.lanCallBridge;}
  // JavaFX Java methods are callable directly; avoid Function.apply on bridge methods.
  function call(method,args,fallback){
    if(!ready||!bridge()){setStatus("Keine Verbindung zur Anwendung");return fallback;}
    try{
      var b=bridge(),a=args||[];
      switch(a.length){case 0:return b[method]();case 1:return b[method](a[0]);case 2:return b[method](a[0],a[1]);case 3:return b[method](a[0],a[1],a[2]);default:throw new Error("Unbekannte Schnittstelle");}
    }catch(e){setStatus("Aktion fehlgeschlagen: "+method);console.error(e);return fallback;}
  }
  function el(tag,cls,text){var n=document.createElement(tag);if(cls)n.className=cls;if(text!==undefined)n.textContent=text;return n;}
  function setStatus(s){$("status").textContent=String(s);}
  window.setStatus=setStatus;
  function led(id,on){$(id).classList.toggle("on",!!on);}
  function peer(){return peers.find(function(p){return p.id===selected;});}
  function online(){var p=peer();return !!(p&&p.online);}
  function initials(name){return String(name||"PC").trim().slice(0,2).toUpperCase()||"PC";}
  function now(){return new Date().toLocaleTimeString("de-DE",{hour:"2-digit",minute:"2-digit"});}
  function save(){try{localStorage.setItem(historyKey,JSON.stringify(history));}catch(e){setStatus("Chatverlauf konnte lokal nicht gespeichert werden");}}
  function load(){
    try{
      var data=JSON.parse(localStorage.getItem(historyKey)||"null");
      if(Array.isArray(data)){history=data;history.forEach(function(m){if(m.kind==="transfer"&&!m.finished&&!m.failed&&!m.cancelled)m.failed=true;if(m.state==="sending")m.state="failed";});}
      else{
        var old=JSON.parse(localStorage.getItem("lan_call_chat_history_v1")||"[]");
        if(Array.isArray(old))old.forEach(function(m){history.push({kind:m.type==="file"?"file":"message",conversation:"legacy",name:m.author||"Datei",text:m.text||"",fileName:m.name,path:m.path,time:m.time,own:m.author==="Du"});});
        if(history.length)save();
      }
      avatar=localStorage.getItem("lan_call_avatar")||"";
    }catch(e){setStatus("Lokaler Verlauf konnte nicht geladen werden");}
  }
  function add(entry){history.push(entry);if(history.length>1500)history.shift();save();}
  function makeContact(id,name,detail,isOnline,icon){
    var button=el("button","contact");button.type="button";button.setAttribute("aria-pressed",String(view!=="files"&&selected===id));button.dataset.peerId=id;
    button.disabled=calling||pendingCall;
    var badge=el("span","contact-icon",icon);
    if(!id)badge.replaceChildren($("networkIcon").content.cloneNode(true));
    button.appendChild(badge);
    var content=el("span","contact-text");content.appendChild(el("span","contact-name",name));content.appendChild(el("span","contact-detail",detail+(unread[id]?" · "+unread[id]+" neu":"")));button.appendChild(content);
    var dot=el("span","led"+(isOnline?" on":""));dot.setAttribute("aria-hidden","true");if(id&&id!=="legacy")button.appendChild(dot);
    button.addEventListener("click",function(){select(id);});return button;
  }
  function renderContacts(){
    var list=$("contacts"),scroll=list.scrollTop,focused=document.activeElement,focusId=focused&&focused.dataset?focused.dataset.peerId:undefined;
    list.textContent="";
    list.appendChild(makeContact("","Alle Geräte","Rundnachricht",false,"LAN"));
    if(history.some(function(m){return m.conversation==="legacy";}))list.appendChild(makeContact("legacy","Alter Verlauf","Nicht zugeordnet",false,"ALT"));
    if(!peers.length)list.appendChild(el("p","empty",ready?"Keine Kontakte gefunden.":"Anwendung wird gestartet …"));
    peers.slice().sort(function(a,b){return Number(b.online)-Number(a.online)||a.name.localeCompare(b.name)||a.id.localeCompare(b.id);}).forEach(function(p){
      list.appendChild(makeContact(p.id,p.name,p.online?"Online · "+p.address:"Offline",p.online,initials(p.name)));
    });
    list.scrollTop=scroll;
    if(focusId!==undefined){Array.prototype.forEach.call(list.querySelectorAll("button"),function(b){if(b.dataset.peerId===focusId&&!b.disabled)b.focus();});}
  }
  function select(id){
    if(calling||pendingCall)return;
    drafts[selected]=$("chatInput").value;selected=id;$("chatInput").value=drafts[id]||"";unread[id]=0;led("rxLed",false);$("rxState").textContent="INAKTIV";
    call("selectUser",[id==="legacy"?"":id]);if(view==="files"||id==="legacy"||(!id&&view==="voice"))view="chat";
    renderContacts();renderView();renderTarget();renderLog(true);renderAudio();
  }
  function renderTarget(){
    var p=peer();
    $("targetName").textContent=view==="files"?"Empfangene Dateien":selected==="legacy"?"Alter Verlauf":p?p.name:"Alle Geräte";
    $("targetDetail").textContent=view==="files"?"Lokaler Dateiverlauf":selected==="legacy"?"Nachrichten aus früheren Versionen":p?(p.online?"Online · "+p.address:"Offline · Text wird vorgemerkt"):"An alle Geräte im lokalen Netzwerk";
    $("voiceTab").disabled=!p&&!calling;
    $("attach").disabled=!online();
    $("attach").title=online()?"Datei senden":"Zum Senden einer Datei einen Online-Kontakt wählen";
    $("voiceTab").title=$("voiceTab").disabled?"Für Sprache einen Kontakt wählen":"Sprachübertragung";
    $("chatInput").disabled=!ready||selected==="legacy";
    $("send").disabled=!ready||selected==="legacy"||!$("chatInput").value.trim();
    $("composerNote").textContent=selected==="legacy"?"Nur lesbar":p?(p.online?"Direkt an "+p.name:"Offline-Nachricht · Versand bei Wiederverbindung"):"Zustellung wird nicht bestätigt.";
    renderVoice();
  }
  function renderView(){
    ["chat","voice","files"].forEach(function(v){$(v+"View").hidden=v!==view;});
    $("chatTab").setAttribute("aria-selected",String(view==="chat"));$("voiceTab").setAttribute("aria-selected",String(view==="voice"));
    $("files").setAttribute("aria-pressed",String(view==="files"));renderTarget();
  }
  function switchView(v){releasePtt();view=v;if(v==="files")unread.files=0;if(v==="chat")unread[selected]=0;renderView();renderContacts();renderLog(true);renderFiles();renderAudio();}
  function messageNode(m){
    var n=el("article","message"+(m.own?" own":""));var meta=el("div","msg-meta");meta.appendChild(el("strong","",m.own?"Du":m.name||"Unbekannt"));meta.appendChild(el("span","",m.time||""));n.appendChild(meta);n.appendChild(el("div","msg-text",m.text||""));
    if(m.state&&m.own)n.appendChild(el("div","msg-state",stateLabels[m.state]||m.state));return n;
  }
  function fileNode(m){
    var n=el("article","file-card"),top=el("div","file-top");top.appendChild(el("strong","",m.fileName||"Datei"));
    if(m.path&&m.path!=="Gesendet"){var b=el("button","key","Öffnen");b.addEventListener("click",function(){call("openFile",[m.path]);});top.appendChild(b);}
    n.appendChild(top);n.appendChild(el("span","technical",m.time||""));return n;
  }
  function transferNode(t){
    var n=el("article","file-card"),top=el("div","file-top");top.appendChild(el("strong","",t.fileName));
    if(!t.finished&&!t.failed&&!t.cancelled){var b=el("button","key",t.cancelling?"Abbruch …":"Abbrechen");b.disabled=!!t.cancelling;b.addEventListener("click",function(){t.cancelling=true;call("cancelFile",[t.id]);renderLog(false);});top.appendChild(b);}
    n.appendChild(top);var bar=el("div","segments");bar.setAttribute("role","progressbar");bar.setAttribute("aria-label","Dateiübertragung");bar.setAttribute("aria-valuenow",String(t.percent||0));for(var i=0;i<24;i++)bar.appendChild(el("i",(i+1)/24*100<=(t.percent||0)?"on":""));n.appendChild(bar);
    n.appendChild(el("span","technical",t.finished?"Gesendet · Empfang nicht bestätigt":t.failed?"Fehlgeschlagen":t.cancelled?"Abgebrochen":(t.percent||0)+"% · "+(t.done||0)+" / "+t.total+" B"));
    if(t.failed||t.cancelled)n.appendChild(el("span","muted","Zum Fortsetzen dieselbe Datei erneut auswählen."));return n;
  }
  function renderLog(scrollBottom){
    var log=$("chatLog"),previous=log.scrollTop,atBottom=log.scrollHeight-log.scrollTop-log.clientHeight<50;log.textContent="";
    history.filter(function(m){return m.conversation===selected;}).forEach(function(m){log.appendChild(m.kind==="file"?fileNode(m):m.kind==="transfer"?transferNode(m):messageNode(m));});
    if(!log.childElementCount)log.appendChild(el("p","empty",selected==="legacy"?"Kein alter Verlauf vorhanden.":"Noch keine Nachrichten."));
    log.scrollTop=scrollBottom||atBottom?log.scrollHeight:previous;
  }
  function renderFiles(){var log=$("fileLog");log.textContent="";history.filter(function(m){return m.conversation==="files";}).forEach(function(m){log.appendChild(fileNode(m));});if(!log.childElementCount)log.appendChild(el("p","empty","Keine Dateien empfangen."));$("fileCount").textContent=String(history.filter(function(m){return m.conversation==="files";}).length);led("filesLed",!!unread.files);}
  function renderVoice(){
    var active=calling||pendingCall;$("stopCall").hidden=!calling;$("pttHold").hidden=!calling||!ptt;
    $("voiceCall").disabled=!ready||pendingCall||(!calling&&!online());
    $("voiceCall").textContent=pendingCall?"Mikrofon wird geöffnet …":calling?"Übertragung beenden":"Übertragung starten";
    $("voiceCall").classList.toggle("active",calling);
    $("voiceState").textContent=pendingCall?"Wird gestartet":calling?"Übertragung aktiv":online()?"Bereit":"Keine Verbindung";
    $("voiceHint").textContent=calling?"Audio wird direkt gesendet. Empfangsbestätigung ist nicht vorgesehen.":online()?"Direkte Sprachübertragung zu "+peer().name:"Wähle einen Online-Kontakt.";
    if(!active){$("duration").textContent="00:00";led("txLed",false);$("txState").textContent="INAKTIV";}
  }
  function renderAudio(){
    $("mic").setAttribute("aria-pressed",String(!muted));$("speaker").setAttribute("aria-pressed",String(!deafened));$("filter").setAttribute("aria-pressed",String(filter));
    led("micLed",ready&&!muted);led("speakerLed",ready&&!deafened);led("filterLed",filter);
    $("micLabel").textContent=muted?"AUS":"AN";$("speakerLabel").textContent=deafened?"AUS":"AN";$("filterLabel").textContent=filter?"AN":"AUS";
    $("audioMode").textContent=ptt?"PUSH-TO-TALK":"OFFENES MIKROFON";
    $("volume").disabled=!peer()||!ready;
    $("dial").classList.toggle("inactive",$("volume").disabled);
    $("dial").title=$("volume").disabled?"Für die Lautstärke einen Kontakt wählen":"Zum Einstellen nach oben oder unten ziehen";
    if(peer()){var v=call("peerVolume",[selected],1);$("volume").value=Math.round(Number(v)*100);}else $("volume").value=0;
    paintVolume();
  }
  function paintVolume(){var v=Number($("volume").value);$("volumeValue").textContent=peer()?v+"%":"—";$("dialNeedle").style.transform="rotate("+(v*2.7-135)+"deg)";}
  function applyAvatar(){var b=$("avatar");b.textContent="";if(avatar&&/^data:image\/(png|jpeg|gif);base64,/.test(avatar)){var img=el("img");img.src=avatar;img.alt="";b.appendChild(img);}else b.textContent=initials($("name").value);$("removeAvatar").hidden=!avatar;}
  window.avatarChanged=function(value){avatar=String(value||"");try{localStorage.setItem("lan_call_avatar",avatar);}catch(e){setStatus("Profilbild nicht dauerhaft gespeichert");}applyAvatar();};
  window.initializeLanCallLive=function(name,f,p,t,ip){ready=true;filter=!!f;ptt=!!p;threshold=Number(t)*100;$("name").value=name;$("ip").textContent=ip;load();applyAvatar();renderContacts();renderView();renderLog(true);renderFiles();renderAudio();};
  window.renderLanCallUsers=function(users){
    // Snapshot may be a JavaFX JSObject array.
    var next=Array.prototype.slice.call(users).map(function(u){return {id:String(u.id),name:String(u.name),online:!!u.online,address:String(u.address)};});
    var signature=JSON.stringify(next.slice().sort(function(a,b){return a.id.localeCompare(b.id);}));
    if(signature===lastPeerSignature)return;lastPeerSignature=signature;peers=next;
    if(selected&&selected!=="legacy"&&!peer()&&!calling&&!pendingCall){drafts[selected]=$("chatInput").value;selected="";$("chatInput").value=drafts[""]||"";call("selectUser",[""]);view="chat";renderLog(true);}
    var count=peers.filter(function(p){return p.online;}).length;
    $("networkState").textContent=count+" online";led("networkLed",count>0);renderContacts();renderView();renderAudio();
  };
  window.showLanCallUpdate=function(version){$("update").hidden=!version;$("update").textContent=version?"Update "+version:"Update";};
  window.callChanged=function(active){pendingCall=false;var was=calling;calling=!!active;if(calling&&!was){started=Date.now();if(view==="voice")$("voiceDisplay").focus();}if(!calling){started=0;releasePtt();}renderContacts();renderTarget();renderAudio();if(!$("settingsOverlay").hidden)$("micDevice").disabled=calling;};
  window.markLanCallSpeaking=function(id){
    var off=id.slice(-4)==="-off",who=off?id.slice(0,-4):id,local=who==="local";
    if(!local&&who!==selected)return;
    var type=local?"tx":"rx",active=!off&&(local?!muted&&calling: !deafened);
    clearTimeout(activityTimers[type]);led(type+"Led",active);$(type+"State").textContent=active?"SPRACHE":"INAKTIV";
    if(active)activityTimers[type]=setTimeout(function(){led(type+"Led",false);$(type+"State").textContent="INAKTIV";},350);
  };
  window.chatEvent=function(conversation,id,name,text,state){
    if(state==="received"){
      add({kind:"message",conversation:conversation,id:id,name:name,text:text,time:now(),own:false});
      if(view!=="chat"||selected!==conversation)unread[conversation]=(unread[conversation]||0)+1;
      renderContacts();if(selected===conversation)renderLog(false);return;
    }
    var m=history.find(function(m){return m.id===id&&m.conversation===conversation&&m.own;});
    if(m&&m.state!=="delivered"){m.state=state;save();if(selected===conversation)renderLog(false);}
  };
  window.addLanCallFileCard=function(name,path){add({kind:"file",conversation:"files",fileName:name,path:path,time:now()});if(view!=="files")unread.files=(unread.files||0)+1;renderFiles();};
  window.addLanCallTransfer=function(id,name,total,conversation){var t={kind:"transfer",id:id,fileName:name,total:total,conversation:conversation,percent:0,time:now()};transfers[id]=t;add(t);renderLog(true);};
  window.updateLanCallTransfer=function(id,done,total,finished,failed,cancelled){var t=transfers[id];if(!t)return;t.done=done;t.total=total;t.percent=finished?100:total?Math.round(done/total*100):0;t.finished=finished;t.failed=failed;t.cancelled=cancelled;if(finished||failed||cancelled)delete transfers[id];save();if(selected===t.conversation)renderLog(false);};
  $("refresh").addEventListener("click",function(){if(call("refresh",[],false)!==false)setStatus("Gerät erneut im LAN angekündigt.");});
  $("chatTab").addEventListener("click",function(){switchView("chat");});$("voiceTab").addEventListener("click",function(){switchView("voice");});$("files").addEventListener("click",function(){switchView(view==="files"?"chat":"files");});
  $("stopCall").addEventListener("click",function(){call("toggleCall",[false]);});
  $("voiceCall").addEventListener("click",function(){if(calling){call("toggleCall",[false]);return;}pendingCall=true;renderVoice();renderContacts();if(call("toggleCall",[true],false)===false){pendingCall=false;renderVoice();renderContacts();}});
  $("mic").addEventListener("click",function(){if(call("setMuted",[!muted],false)!==false){muted=!muted;if(muted){led("txLed",false);$("txState").textContent="INAKTIV";}renderAudio();}});
  $("speaker").addEventListener("click",function(){if(call("setDeafened",[!deafened],false)!==false){deafened=!deafened;if(deafened){led("rxLed",false);$("rxState").textContent="INAKTIV";}renderAudio();}});
  $("filter").addEventListener("click",function(){if(call("setFilter",[!filter],false)!==false){filter=!filter;renderAudio();}});
  $("volume").addEventListener("input",function(){if(peer()){paintVolume();call("setPeerVolume",[selected,Number(this.value)/100]);}});
  var dialDrag=null;
  $("dial").addEventListener("mousedown",function(e){if(!peer())return;e.preventDefault();dialDrag={y:e.clientY,value:Number($("volume").value)};});
  document.addEventListener("mousemove",function(e){if(!dialDrag)return;$("volume").value=Math.max(0,Math.min(100,dialDrag.value+dialDrag.y-e.clientY));paintVolume();call("setPeerVolume",[selected,Number($("volume").value)/100]);});
  document.addEventListener("mouseup",function(){dialDrag=null;});
  window.addEventListener("blur",function(){dialDrag=null;});
  $("avatar").addEventListener("click",function(){call("chooseAvatar");});$("removeAvatar").addEventListener("click",function(){window.avatarChanged("");});
  $("name").addEventListener("change",function(){var val=this.value.trim().replace(/\|/g,"")||"Mein PC";this.value=val;call("setName",[val]);applyAvatar();});
  $("name").addEventListener("keydown",function(e){if(e.key==="Enter")this.blur();});
  $("attach").addEventListener("click",function(){if(online())call("chooseFile");});
  $("chatInput").addEventListener("input",renderTarget);
  $("chatInput").addEventListener("keydown",function(e){if(e.key==="Enter"&&!e.shiftKey&&!e.isComposing){e.preventDefault();send();}});
  function send(){
    var text=$("chatInput").value.trim();if(!text||!ready||selected==="legacy")return;
    var id=Date.now().toString(36)+"-"+Math.random().toString(36).slice(2);
    var m={kind:"message",conversation:selected,id:id,name:"Du",text:text,time:now(),own:true,state:"sending"};add(m);
    if(call("sendChat",[text,selected,id],false)===false){m.state="failed";save();}else {$("chatInput").value="";drafts[selected]="";}
    renderTarget();renderLog(true);$("chatInput").focus();
  }
  $("composer").addEventListener("submit",function(e){e.preventDefault();send();});
  $("update").addEventListener("click",function(){call("update");});
  function fillDevices(id,input,current){var s=$(id);s.textContent="";var names=String(call("audioDevices",[input],"")||"").split("\u001f").filter(Boolean);var option=el("option","","Systemstandard");option.value="";s.appendChild(option);names.forEach(function(name){var o=el("option","",name);o.value=name;s.appendChild(o);});if(current&&names.indexOf(current)===-1){var missing=el("option","",current+" (nicht verfügbar)");missing.value=current;s.appendChild(missing);}s.value=current||"";}
  function openSettings(){fillDevices("micDevice",true,call("micDevice",[],""));fillDevices("speakerDevice",false,call("speakerDevice",[],""));$("micDevice").disabled=calling||pendingCall;$("ptt").checked=ptt;$("threshold").value=threshold;$("thresholdValue").textContent=threshold.toFixed(1)+"%";$("settingsOverlay").hidden=false;$("closeSettings").focus();}
  function closeSettings(){$("settingsOverlay").hidden=true;$("settings").focus();}
  $("settings").addEventListener("click",openSettings);$("closeSettings").addEventListener("click",closeSettings);$("doneSettings").addEventListener("click",closeSettings);
  $("micDevice").addEventListener("change",function(){call("setMicDevice",[this.value]);});$("speakerDevice").addEventListener("change",function(){call("setSpeakerDevice",[this.value]);});
  $("ptt").addEventListener("change",function(){releasePtt();ptt=this.checked;call("setPushToTalk",[ptt]);renderAudio();renderVoice();});
  $("threshold").addEventListener("input",function(){threshold=Number(this.value);$("thresholdValue").textContent=threshold.toFixed(1)+"%";call("setSpeechThreshold",[threshold/100]);});
  function engagePtt(){if(!pressed&&ptt&&calling){pressed=true;call("setPttPressed",[true]);$("pttHold").setAttribute("aria-pressed","true");$("pttHold").textContent="Senden · Loslassen zum Stoppen";}}
  function releasePtt(){if(pressed){pressed=false;call("setPttPressed",[false]);$("pttHold").setAttribute("aria-pressed","false");$("pttHold").textContent="Gedrückt halten zum Sprechen";}}
  $("pttHold").addEventListener("mousedown",function(e){e.preventDefault();engagePtt();});
  document.addEventListener("mouseup",releasePtt);
  $("pttHold").addEventListener("keydown",function(e){if(e.code==="Space"&&!e.repeat){e.preventDefault();engagePtt();}});
  document.addEventListener("keydown",function(e){
    if(e.key==="Escape"&&!$("settingsOverlay").hidden){closeSettings();return;}
    if(e.key==="Tab"&&!$("settingsOverlay").hidden){var items=$("settingsOverlay").querySelectorAll("button:not(:disabled),select:not(:disabled),input:not(:disabled)");if(e.shiftKey&&document.activeElement===items[0]){e.preventDefault();items[items.length-1].focus();}else if(!e.shiftKey&&document.activeElement===items[items.length-1]){e.preventDefault();items[0].focus();}}
    var node=e.target;if(ptt&&calling&&e.code==="Space"&&!e.repeat&&!/^(INPUT|TEXTAREA|SELECT|BUTTON)$/.test(node.tagName)&&$("settingsOverlay").hidden){e.preventDefault();engagePtt();}
  });
  document.addEventListener("keyup",function(e){if(e.code==="Space"&&pressed){e.preventDefault();releasePtt();}});
  window.addEventListener("blur",releasePtt);document.addEventListener("visibilitychange",function(){if(document.hidden)releasePtt();});
  setInterval(function(){if(calling&&started){var s=Math.floor((Date.now()-started)/1000);$("duration").textContent=String(Math.floor(s/60)).padStart(2,"0")+":"+("0"+s%60).slice(-2);}},250);
  renderContacts();renderView();renderLog(true);renderFiles();renderAudio();
})();

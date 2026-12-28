/* Browser-side regression tests. No network traffic; bridge is deliberately mocked. */
const assert=require("node:assert/strict");
const { chromium, webkit }=require("playwright");
const path=require("node:path");
const os=require("node:os");
const {pathToFileURL}=require("node:url");
(async()=>{
  for(const [name,browserType,options] of [["Chromium",chromium,{executablePath:process.env.CHROMIUM_PATH||undefined,args:["--no-sandbox"]}],["WebKit",webkit,{}]]){
    let browser;
    try{browser=await browserType.launch(options);}catch(e){if(name==="WebKit"){console.log("WebKit unavailable: "+e.message.split("\n")[0]);continue;}throw e;}
    const page=await browser.newPage({viewport:{width:950,height:620}});
    const errors=[];page.on("pageerror",e=>errors.push(e.message));
    await page.goto(pathToFileURL(path.resolve("src/main/resources/lan_call_minimal_desktop_ui.html")).href);
    await page.evaluate(()=>{
      localStorage.clear();window.calls=[];window.volumes={};
      const track=(method,...args)=>calls.push([method,...args]);
      window.lanCallBridge={
        selectUser:id=>track("selectUser",id),refresh:()=>track("refresh"),peerVolume:id=>volumes[id]??1,setPeerVolume:(id,v)=>{volumes[id]=v;track("volume",id,v);},
        toggleCall:v=>{track("toggleCall",v);callChanged(v);},setMuted:v=>track("mute",v),setDeafened:v=>track("speaker",v),setFilter:v=>track("filter",v),
        sendChat:(text,to,id)=>{track("chat",text,to,id);chatEvent(to,id,"","","queued");},chooseFile:()=>track("file"),chooseAvatar:()=>track("avatar"),
        audioDevices:input=>input?"MIC-A":"SPK-B",micDevice:()=> "MIC-A",speakerDevice:()=> "SPK-B",setMicDevice:v=>track("micDevice",v),setSpeakerDevice:v=>track("speakerDevice",v),
        setPushToTalk:v=>track("ptt",v),setPttPressed:v=>track("pressed",v),setSpeechThreshold:v=>track("threshold",v),setName:v=>track("name",v),
        cancelFile:id=>track("cancel",id),openFile:path=>track("open",path),update:()=>track("update")
      };
      initializeLanCallLive("Studio-PC",true,false,.025,"192.168.1.20");
      window.testPeers=[{id:"a",name:"Werkstatt",online:true,address:"192.168.1.21"},{id:"b",name:"Notebook",online:false,address:"192.168.1.22"}];renderLanCallUsers(testPeers);
    });
    const check=async(sel,text)=>assert.ok((await page.locator(sel).innerText()).includes(text),sel+" should show "+text);
    assert.equal(await page.locator("#attach").isDisabled(),true);
    await page.locator('[data-peer-id="a"]').click();await check("#targetName","Werkstatt");assert.equal(await page.locator("#attach").isDisabled(),false);
    await page.evaluate(()=>renderLanCallUsers(testPeers.slice().reverse()));
    assert.equal(await page.locator('[data-peer-id="a"]').getAttribute("aria-pressed"),"true");
    await page.locator("#chatInput").fill("Testnachricht");await page.locator("#send").click();await check("#chatLog","Vorgemerkt");
    await page.evaluate(()=>{let c=calls.find(x=>x[0]==="chat");chatEvent("a",c[3],"","","delivered");chatEvent("a",c[3],"","","pending");});await check("#chatLog","Zugestellt");
    await page.locator('[data-peer-id="b"]').click();assert.equal(await page.locator("#attach").isDisabled(),true);assert.ok(!(await page.locator("#chatLog").innerText()).includes("Testnachricht"));
    await page.evaluate(()=>chatEvent("b","r1","Notebook","Hallo","received"));await check("#chatLog","Hallo");
    await page.locator('[data-peer-id="a"]').click();await page.locator("#voiceTab").click();await page.locator("#voiceCall").click();await check("#voiceState","Übertragung aktiv");assert.equal(await page.locator('[data-peer-id="b"]').isDisabled(),true);
    await page.locator("#voiceCall").click();await check("#voiceState","Bereit");
    await page.locator("#settings").click();assert.equal(await page.locator("#micDevice").inputValue(),"MIC-A");assert.equal(await page.locator("#speakerDevice").inputValue(),"SPK-B");await page.locator("#ptt").check();await page.locator("#doneSettings").click();await page.locator("#chatTab").click();
    await page.locator("#chatInput").fill("mit Leerzeichen");await page.locator("#chatInput").press("Space");assert.ok((await page.locator("#chatInput").inputValue()).endsWith(" "));
    await page.locator("#mic").click();await check("#micLabel","AUS");await page.locator("#speaker").click();await check("#speakerLabel","AUS");
    await page.locator("#attach").click();
    await page.evaluate(()=>{addLanCallTransfer("t1","test.bin",100,"a");updateLanCallTransfer("t1",30,100,false,false,false);});await check("#chatLog","30%");await page.getByRole("button",{name:"Abbrechen",exact:true}).click();
    await page.evaluate(()=>updateLanCallTransfer("t1",30,100,false,false,true));await check("#chatLog","Abgebrochen");
    await page.evaluate(()=>addLanCallFileCard("receive.txt","/tmp/receive.txt"));await page.locator("#files").click();await check("#fileLog","receive.txt");await page.getByRole("button",{name:"Öffnen",exact:true}).click();
    await page.locator("#files").click();
    await page.evaluate(()=>showLanCallUpdate("1.1"));assert.equal(await page.locator("#update").isVisible(),true);await page.evaluate(()=>showLanCallUpdate(""));assert.equal(await page.locator("#update").isVisible(),false);
    await page.locator("#voiceTab").click();
    await page.screenshot({path:path.join(os.tmpdir(),"lancall-"+name+".png")});
    await page.setViewportSize({width:744,height:482});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    await page.screenshot({path:path.join(os.tmpdir(),"lancall-"+name+"-small.png")});
    assert.deepEqual(errors,[]);await browser.close();console.log(name+": UI regression scenarios passed");
  }
})().catch(e=>{console.error(e);process.exit(1);});

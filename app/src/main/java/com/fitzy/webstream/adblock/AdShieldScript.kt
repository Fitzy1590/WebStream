package com.fitzy.webstream.adblock

/** Document-start JS: popup block, overlay removal, in-page video-ad skipping, YouTube ad-data pruning. */
object AdShieldScript {
    val JS: String = """
(function(){
  if(window.__wsShield)return;window.__wsShield=1;
  // Popups only with a real user gesture.
  var ow=window.open;
  window.open=function(){try{if(navigator.userActivation&&navigator.userActivation.isActive)return ow.apply(window,arguments);}catch(e){}return null;};

  // YouTube: strip ad payloads from player responses before the player sees them.
  if(/(^|\.)youtube(-nocookie)?\.com${'$'}/.test(location.hostname)){
    var KEYS=['adPlacements','adSlots','playerAds','adBreakHeartbeatParams'];
    var prune=function(o){try{if(o&&typeof o==='object'){for(var i=0;i<KEYS.length;i++){if(KEYS[i] in o)delete o[KEYS[i]];}if(o.playerResponse)prune(o.playerResponse);}}catch(e){}return o;};
    var jp=JSON.parse;JSON.parse=function(){return prune(jp.apply(this,arguments));};
    try{var rj=Response.prototype.json;Response.prototype.json=function(){return rj.apply(this,arguments).then(prune);};}catch(e){}
  }

  // Skip buttons + fast-forward ad videos so the real video starts at once.
  var SKIP=['.ytp-ad-skip-button','.ytp-ad-skip-button-modern','.ytp-skip-ad-button','.videoAdUiSkipButton','.jw-skip','.vjs-ad-skip-button','.fp-skip','#skip-ad','.plyr__ads .skip','[class*="skip" i][class*="btn" i]','[class*="skip" i][class*="button" i]','.skip-ad','[class*="skip-ad" i]','[id*="skip-ad" i]','button[aria-label^="Skip" i]'];
  var AD='.ad-showing,.ad-interrupting,.jw-flag-ads,.vjs-ad-playing,.vjs-ad-loading,.ima-ad-container,.jw-flag-ads-vpaid,.plyr--ad,.fp-ad,[class*="preroll" i],[class*="pre-roll" i],[class*="ad-playing" i],[class*="ad-overlay" i],[class*="advertisement" i],.video-ads .ytp-ad-player-overlay';
  function tick(){
    try{
      for(var i=0;i<SKIP.length;i++){var b=document.querySelector(SKIP[i]);if(b&&b.offsetParent!==null)b.click();}
      var adNow=!!document.querySelector(AD);
      var vs=document.querySelectorAll('video');
      for(var j=0;j<vs.length;j++){var v=vs[j];
        if(adNow&&isFinite(v.duration)&&v.duration>0&&v.duration<120&&v.currentTime<v.duration-0.3){
          if(!v.__wsPrev)v.__wsPrev={m:v.muted,r:v.playbackRate};
          v.muted=true;v.playbackRate=16;try{v.currentTime=v.duration-0.1;}catch(e){}
        }else if(v.__wsPrev&&!adNow){
          v.muted=v.__wsPrev.m;v.playbackRate=v.__wsPrev.r;v.__wsPrev=null;
          if(v.paused)v.play().catch(function(){});
        }
      }
    }catch(e){}
  }
  setInterval(tick,400);

  // Remove full-screen high-z-index overlays (click-jack / interstitial ads) that contain no video.
  function check(el){try{
    if(!el||el.nodeType!==1)return;var cs=getComputedStyle(el);
    if(cs.position!=='fixed'&&cs.position!=='absolute')return;
    if((parseInt(cs.zIndex)||0)<9999)return;
    var r=el.getBoundingClientRect();if(r.width<innerWidth*0.6||r.height<innerHeight*0.6)return;
    if(el.querySelector('video,input,form,iframe[src*="youtube"]'))return;
    el.remove();document.documentElement.style.overflow='auto';
  }catch(e){}}
  (function init(){
    if(!document.documentElement){setTimeout(init,0);return;}
    new MutationObserver(function(ms){ms.forEach(function(m){m.addedNodes.forEach(check);});}).observe(document.documentElement,{childList:true,subtree:true});
  })();
})();
""".trimIndent()
}

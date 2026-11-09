package com.fitzy.webstream.proxy

import java.util.Locale

/** JS injected at document start (via WebViewCompat.addDocumentStartJavaScript). */
object PageScripts {
    /** 1c: override navigator.geolocation, timezone and language for the target country. */
    fun geoSpoof(g: GeoPoint): String = """
(function(){
  var lat=${fmt(g.lat)}, lon=${fmt(g.lon)};
  function pos(){ var j=(Math.random()-0.5)*0.01;
    return {coords:{latitude:lat+j,longitude:lon+j,accuracy:25,altitude:null,altitudeAccuracy:null,heading:null,speed:null},timestamp:Date.now()}; }
  var geo={
    getCurrentPosition:function(ok){ setTimeout(function(){ ok(pos()); },50); },
    watchPosition:function(ok){ setTimeout(function(){ ok(pos()); },50); return 1; },
    clearWatch:function(){}
  };
  try{ Object.defineProperty(navigator,'geolocation',{get:function(){return geo;},configurable:true}); }catch(e){}
  try{ var r=Intl.DateTimeFormat.prototype.resolvedOptions;
    Intl.DateTimeFormat.prototype.resolvedOptions=function(){var o=r.call(this);o.timeZone='${g.timezone}';return o;}; }catch(e){}
  try{ Object.defineProperty(navigator,'language',{get:function(){return '${g.language}';}});
    Object.defineProperty(navigator,'languages',{get:function(){return ['${g.language}'];}}); }catch(e){}
})();
""".trimIndent()

    /** 1e: stop WebRTC from exposing the real IP when a proxy is active. */
    val WEBRTC_GUARD: String = """
(function(){
  var C=window.RTCPeerConnection||window.webkitRTCPeerConnection; if(!C) return;
  function P(cfg){ cfg=cfg||{}; cfg.iceTransportPolicy='relay'; cfg.iceServers=[]; return new C(cfg); }
  P.prototype=C.prototype;
  window.RTCPeerConnection=P; window.webkitRTCPeerConnection=P;
})();
""".trimIndent()

    private fun fmt(d: Double) = String.format(Locale.ROOT, "%.6f", d)
}

package com.fitzy.webstream.adblock

/**
 * Neutered stand-ins for ad/analytics scripts (uBO "redirect resources" idea). Serving a working stub instead of
 * blocking is what stops players that wait on the ad SDK from hanging: the SDK "loads", reports an ad error,
 * and the player falls straight through to the real video.
 */
object AdResources {
    class Stub(val mime: String, val body: String)

    fun match(url: String): Stub? {
        val u = url.lowercase().substringBefore('#')
        val noQuery = u.substringBefore('?')
        return when {
            u.contains("imasdk.googleapis.com") && noQuery.endsWith(".js") || noQuery.endsWith("/ima3.js") || noQuery.endsWith("/ima3_dai.js") -> Stub(JS, IMA)
            u.contains("pagead2.googlesyndication.com/pagead/js/adsbygoogle.js") || noQuery.endsWith("/show_ads.js") -> Stub(JS, ADSBYGOOGLE)
            u.contains("googletagservices.com/tag/js/gpt.js") || u.contains("securepubads.g.doubleclick.net/tag/js/gpt.js") || u.contains("pagead2.googlesyndication.com/tag/js/gpt.js") -> Stub(JS, GPT)
            u.contains("doubleclick.net/instream/ad_status.js") -> Stub(JS, "window.google_ad_status=1;")
            u.contains("google-analytics.com/analytics.js") || u.contains("google-analytics.com/ga.js") -> Stub(JS, GA)
            VMAP.containsMatchIn(noQuery) -> Stub("application/xml", "<?xml version=\"1.0\"?><vmap:VMAP xmlns:vmap=\"http://www.iab.net/videosuite/vmap\" version=\"1.0\"></vmap:VMAP>")
            u.contains("pubads.g.doubleclick.net/gampad/ads") || VAST.containsMatchIn(u) -> Stub("application/xml", "<?xml version=\"1.0\"?><VAST version=\"3.0\"></VAST>")
            else -> null
        }
    }

    private val VAST = Regex("""(^|[/_.=-])vast([/_.?&=-]|$)""")
    private val VMAP = Regex("""(^|[/_.=-])vmap([/_.?&=-]|$)""")
    private const val JS = "application/javascript"
    private const val ADSBYGOOGLE = "(function(){window.adsbygoogle=window.adsbygoogle||[];window.adsbygoogle.loaded=true;window.adsbygoogle.push=function(){};})();"
    private const val GA = "(function(){var n=function(){};window.ga=n;window.ga.q=[];window._gaq={push:n};window.GoogleAnalyticsObject='ga';})();"
    private const val GPT = "(function(){var n=function(){};var c=new Proxy(n,{get:function(t,k){return k==='then'?undefined:c},apply:function(){return c}});" +
        "window.googletag={cmd:{push:function(f){try{f()}catch(e){}}},apiReady:true,pubadsReady:true,pubads:function(){return c},defineSlot:function(){return c}," +
        "defineOutOfPageSlot:function(){return c},enableServices:n,display:n,destroySlots:n,sizeMapping:function(){return c},companionAds:function(){return c},content:function(){return c}};})();"
    private const val IMA = "(function(){var ima={};" +
        "ima.AdsLoader=function(){this.l={};};" +
        "ima.AdsLoader.prototype={addEventListener:function(t,f){(this.l[t]=this.l[t]||[]).push(f);},removeEventListener:function(){}," +
        "requestAds:function(){var s=this;setTimeout(function(){var e={type:'adError',getError:function(){return{getMessage:function(){return'blocked'},getErrorCode:function(){return 1009},getType:function(){return'adLoadError'}}},getUserRequestContext:function(){}};" +
        "(s.l['adError']||[]).forEach(function(f){try{f(e)}catch(x){}});},0);},contentComplete:function(){},destroy:function(){},getSettings:function(){return ima.settings}};" +
        "ima.AdDisplayContainer=function(){};ima.AdDisplayContainer.prototype={initialize:function(){},destroy:function(){}};" +
        "ima.AdsRequest=function(){};ima.AdsRenderingSettings=function(){};" +
        "ima.ImaSdkSettings=function(){};ima.ImaSdkSettings.prototype={setLocale:function(){},setVpaidMode:function(){},setDisableCustomPlaybackForIOS10Plus:function(){},setPlayerType:function(){},setPlayerVersion:function(){},setAutoPlayAdBreaks:function(){}};" +
        "ima.ImaSdkSettings.VpaidMode={DISABLED:0,ENABLED:1,INSECURE:2};ima.settings=new ima.ImaSdkSettings();" +
        "ima.AdsManagerLoadedEvent={Type:{ADS_MANAGER_LOADED:'adsManagerLoaded'}};ima.AdErrorEvent={Type:{AD_ERROR:'adError'}};" +
        "ima.AdEvent={Type:{ALL_ADS_COMPLETED:'allAdsCompleted',CONTENT_RESUME_REQUESTED:'contentResumeRequested',CONTENT_PAUSE_REQUESTED:'contentPauseRequested',LOADED:'loaded',STARTED:'started',COMPLETE:'complete',AD_ERROR:'adError'}};" +
        "ima.ViewMode={NORMAL:'normal',FULLSCREEN:'fullscreen'};ima.VERSION='3.0.0';" +
        "window.google=window.google||{};window.google.ima=ima;})();"
}

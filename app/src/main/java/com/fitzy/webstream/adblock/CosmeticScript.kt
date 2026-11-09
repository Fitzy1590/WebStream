package com.fitzy.webstream.adblock

/** Builds the JS that hides ad elements. Each selector is inserted separately so one invalid selector can't drop the rest. */
object CosmeticScript {
    fun build(selectors: List<String>): String {
        if (selectors.isEmpty()) return ""
        val arr = selectors.joinToString(",", "[", "]") { quote(it) }
        return "(function(a){if(document.__wsCos)return;document.__wsCos=1;" +
            "var s=document.createElement('style');(document.head||document.documentElement).appendChild(s);var sh=s.sheet;" +
            "for(var i=0;i<a.length;i++){try{sh.insertRule(a[i]+'{display:none!important}',sh.cssRules.length)}catch(e){}}})($arr);"
    }

    internal fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when (c) {
            '\\' -> sb.append("\\\\"); '"' -> sb.append("\\\""); '\n' -> sb.append("\\n"); '\r' -> sb.append("\\r")
            '<' -> sb.append("\\u003c"); ' ' -> sb.append("\\u2028"); ' ' -> sb.append("\\u2029")
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }
}

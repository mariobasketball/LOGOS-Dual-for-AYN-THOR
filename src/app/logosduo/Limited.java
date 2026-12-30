package app.logosduo;

import android.webkit.CookieManager;

import java.util.ArrayDeque;

/**
 * Logos' own "limited view" shows a book as plain text, without the graphics that the full view needs.
 * Every page of Logos carries a note about which of the two to show. For the limited view the app changes that
 * note as the page opens. Nothing is stored for it and nothing about it is sent.
 */
final class Limited {
    /** Logos' name for the choice, if someone uses the links in Logos' own page. */
    static final String LINK = "cookie-flag-isSinaiXDisabled";
    static final String SCRIPT = "(function(){if(location.host!=='app.logos.com'||window.__duoPlain||document.readyState==='complete'"
            + "||document.cookie.indexOf('" + LINK + "=')>=0)return;window.__duoPlain=1;var was=JSON.parse;"
            // A book's panel as the limited view wants it, still at the same place. It knows the place the app remembers
            // ("textPosition") only by its number; the rest of it brings up "Something went wrong".
            + "function plain(s){var at={resourceId:s.resourceId},from=s.initialLocation||{},n=0,k;for(k in from){at[k]=from[k];n++}"
            + "var q=location.pathname.indexOf(encodeURIComponent(s.resourceId))>0&&/[0-9]+$/.exec(new URLSearchParams(location.search).get('textPosition'));"
            + "if(!n&&q)at.offset=q[0];else if(!n&&s.pendingResourceOffset!=null)at.offset=String(s.pendingResourceOffset);"
            + "['referenceInputAnchorData','initialLocation','resourceFileInfoState','hasFetchedLicensedReverseInterlinears','historyProps',"
            + "'pendingResourceOffset','hasLicensedReverseInterlinears','resourceInfo','loadingSuggestions'].forEach(function(x){delete s[x]});"
            + "s.displayKind='classic';s.useSinaiX=false;s.isLoading=true;s.navigationId=2;s.pendingArticleRequest=at;s.currentPosition=[];"
            + "s.resourceData={articles:[],articlesLoading:[],previousArticleId:null,nextArticleId:null,latestArticleId:null,resourceLength:0,"
            + "resourceStart:0,matchedReference:null,latestJumpRequestKey:null,topPadding:0}}"
            + "JSON.parse=function(t){var o=was.apply(this,arguments),k,s;if(o&&typeof o==='object'&&typeof t==='string'){"
            + "if(o.featureFlags&&o.featureFlags.isSinaiXDisabled===false)o.featureFlags.isSinaiXDisabled=true;"
            + "if(t.indexOf('\"displayKind\":\"sinaix\"')>0)for(k in o){s=o[k]&&o[k].state;if(s&&s.displayKind==='sinaix')plain(s)}}return o};"
            + "addEventListener('load',function(){JSON.parse=was})})();";
    private static final ArrayDeque<Object[]> waiting = new ArrayDeque<>();

    private Limited() {}

    static boolean is(PaneActivity.Tab t) { return t.way.equals(Check.LIMITED); }

    /** Runs "go", which loads a page of Logos in t, as soon as both screens have the same sign-in. */
    static void load(PaneActivity.Tab t, Runnable go) {
        if (Own.ready()) { go.run(); return; }
        waiting.add(new Object[]{t, go});
    }

    static void next() {
        while (Own.ready() && !waiting.isEmpty()) {
            Object[] job = waiting.poll();
            if (((PaneActivity.Tab) job[0]).web != null) ((Runnable) job[1]).run(); // else closed while it waited
        }
    }

    /**
     * Logos' page has links of its own to turn the limited view on and off, and notes the choice in a cookie.
     * Returns what such a link has just chosen, or null. The app remembers it for this screen, and the cookie goes.
     */
    static Boolean chosen() {
        String all = CookieManager.getInstance().getCookie(Hub.HOST);
        if (all == null || !all.contains(LINK + "=")) return null;
        CookieManager.getInstance().setCookie(Hub.HOST, LINK + "=; Max-Age=0; Path=/");
        return all.contains(LINK + "=true");
    }
}

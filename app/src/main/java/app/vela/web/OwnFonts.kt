package app.vela.web

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * A hidden page draws its text in the phone's own font. Google's pages ask for "Google Sans" by
 * name, and the web engine then borrows it from Google Play services: Android closes an app that
 * holds something of theirs at the moment they restart. Nobody sees the text of a hidden page.
 */
internal object OwnFonts {
    private const val STYLE =
        "(function(){try{var s=new CSSStyleSheet();" +
            "s.replaceSync('*,*::before,*::after{font-family:sans-serif !important}');" +
            "document.adoptedStyleSheets=[s]}catch(e){}})()"

    /** Call once, when the view is created and before it opens a page. */
    fun install(wv: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        WebViewCompat.addDocumentStartJavaScript(wv, STYLE, setOf("https://google.com", "https://*.google.com"))
    }
}

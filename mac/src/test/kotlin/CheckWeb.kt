package tricorder

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.nucleusframework.application.Window
import dev.nucleusframework.application.nucleusApplication
import kotlinx.coroutines.delay
import kotlin.system.exitProcess

/** Opens the offline creator in the real web view and tells what it shows. */
fun main(args: Array<String>) = nucleusApplication(args) {
    Window(onCloseRequest = ::exitApplication, title = "Check") {
        val scope = rememberCoroutineScope(); val all = remember { Everything(scope) }
        LaunchedEffect(Unit) { for (job in Screen.jobs) job() }
        LaunchedEffect(Unit) {
            suspend fun js(s: String): String { var r: String? = null; all.d.crew.view.evaluateJavascript(s) { r = it }; var n = 0; while (r == null && n++ < 100) delay(50); return r ?: "no answer" }
            all.d.workbench = true; all.m.openPadd("CREW"); all.d.creator.translate(true); all.d.ask = spot("/", "Page.title.home", "ru"); delay(9000)
            println("offline " + js("location.href + ' | ' + localStorage.getItem('settings.language') + ' | ' + document.body.innerText.length + ' letters | marks ' + typeof window.staKeys"))
            js("paddHost.postMessage(JSON.stringify({ kind: 'nopage' }))"); delay(500); println("message " + all.d.status)
            js("download('hello', 'check.txt', 'text/plain')"); delay(1500); println("file " + all.d.status)
            fun code(path: String, host: String) = java.net.Socket("127.0.0.1", java.net.URI(all.home.origin).port).use { it.getOutputStream().write("POST $path HTTP/1.1\r\nHost: $host\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); it.getInputStream().bufferedReader().readLine() }
            println("guess " + code("/__padd/guess", all.home.origin.drop(7)) + " | other name " + code("/", "example.org"))
            all.d.crew.open("$STA_ONLINE/"); delay(15000)
            println("online " + js("location.href + ' | host ' + typeof window.paddHost + ' | ' + localStorage.getItem('settings.language') + ' | ' + document.body.innerText.length") + " | app " + all.d.crew.url + " | problem " + all.d.crew.problem)
            all.d.status = ""; js("paddHost.postMessage(JSON.stringify({ kind: 'nopage' }))"); delay(1000); println("message " + all.d.status)
            all.d.web.open("https://example.org/"); all.m.page = "WEB"; delay(6000); println("web " + all.d.web.url + " | " + all.d.web.title + " | " + all.d.web.problem)
            exitProcess(0)
        }
        Kit(all) { App(all.m, all.d, all.u); Pages(all.home) }
    }
}

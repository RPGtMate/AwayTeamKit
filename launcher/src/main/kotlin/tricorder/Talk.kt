package tricorder

import android.app.role.RoleManager
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Build.VERSION.SDK_INT
import android.provider.CalendarContract
import android.provider.Settings.ACTION_HOME_SETTINGS

// Everything that asks the user something.

fun HomeActivity.panel(title: String, about: String = "") = Panel(this, look, title, about)

fun HomeActivity.menu(key: String) { val p = panel(name(key)); val at = layout.pins.indexOf(key)
    if (at < 0) p.key(t("MAKE IT A FAVOURITE")) { pin(key) } else { val on = layout.pins.withIndex().filter { it.value != null }.map { it.index }; val n = on.indexOf(at); if (n > 0) p.key(t("MOVE UP")) { layout.move(at, on[n - 1]); keep() }; if (n < on.size - 1) p.key(t("MOVE DOWN")) { layout.move(at, on[n + 1]); keep() }; p.key(t("REMOVE FROM FAVOURITES")) { layout.pins[at] = null; keep() } }
    folder?.takeIf { key in it.apps }?.let { f -> p.key(t("REMOVE FROM THIS FOLDER")) { f.apps.remove(key); keep() } }
    p.key(t("PUT INTO A FOLDER")) { val q = panel(t("PUT INTO A FOLDER"), name(key)); for (f in layout.folders) if (key !in f.apps) q.key(f.title) { f.apps += key; beep("ok"); keep() }; q.key(t("NEW FOLDER")) { newFolder(key) }.shut() }
    if (catalog[key] != null) p.key(t("APP INFO")) { if (!catalog.about(key)) beep("denied") }; p.shut() }
fun HomeActivity.pin(key: String) { val i = layout.free(); if (i >= 0) { layout.pins[i] = key; beep("ok"); return keep() }
    val p = panel(t("ALL %s PLACES ARE TAKEN", layout.room), t("Which favourite shall make room for %s?", name(key))); layout.pins.forEachIndexed { n, k -> if (k != null) p.key(name(k)) { layout.pins[n] = key; beep("ok"); keep() } }; p.shut() }
/** An arranged app that is not there: removed, switched off, or in a paused profile. */
fun HomeActivity.lost(key: String) { beep("denied"); panel(name(key), t("This app is not available now. It may have been removed or switched off. Its place is kept.")).key(t("CHOOSE ANOTHER APP")) { choose(t("CHOOSE ANOTHER APP")) { n -> layout.replace(key, n); keep(); rebuild() } }
    .key(t("REMOVE IT")) { layout.replace(key, null); keep(); rebuild() }.shut() }
fun HomeActivity.choose(title: String, then: (String) -> Unit) { val p = panel(title); for (e in catalog.all) p.key(e.label) { then(e.key) }; p.shut() }

fun HomeActivity.newFolder(with: String? = null) { val p = panel(t("NEW FOLDER")); val f = p.ask(t("NAME")); p.key(t("CREATE")) { val n = f.text.toString().trim().take(40); if (n.isEmpty()) beep("denied") else { val x = Folder((layout.folders.maxOfOrNull { it.id } ?: 0) + 1, n); if (with != null) x.apps += with; layout.folders += x; beep("ok"); keep(); if (with == null) fillFolder(x) } }.shut() }
fun HomeActivity.folderMenu(f: Folder) { val p = panel(f.title); val i = layout.folders.indexOf(f); if (i > 0) p.key(t("MOVE UP")) { layout.folders.removeAt(i); layout.folders.add(i - 1, f); keep() }
    p.key(t("RENAME")) { val q = panel(t("RENAME")); val x = q.ask(t("NAME"), f.title); q.key(t("KEEP")) { x.text.toString().trim().take(40).takeIf { it.isNotEmpty() }?.let { f.title = it; keep() } }.shut() }
    p.key(t("ADD OR REMOVE APPS")) { fillFolder(f) }.key(t("DELETE THE FOLDER")) { panel(t("DELETE THE FOLDER"), t("The apps in it stay on the device.")).key(t("DELETE")) { layout.folders.remove(f); layout.keys.remove("folder:${f.id}"); if (folder == f) folder = null; beep("close"); keep(); rebuild() }.shut() }.shut() }
fun HomeActivity.fillFolder(f: Folder) { val d = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert); val all = catalog.all; val now = f.apps.toMutableSet()
    d.setTitle(f.title).setMultiChoiceItems(all.map { it.label }.toTypedArray(), BooleanArray(all.size) { all[it].key in now }) { _, i, on -> if (on) now += all[i].key else now -= all[i].key }.setPositiveButton(t("KEEP")) { _, _ -> f.apps.retainAll(now); f.apps += all.map { it.key }.filter { it in now && it !in f.apps }; beep("ok"); keep() }.setNegativeButton(t("CLOSE"), null).show() }

fun HomeActivity.event(e: Event, day: String) { val hours = if (e.day) t("ALL DAY") else android.text.format.DateFormat.getTimeFormat(this).let { it.format(e.from) + " – " + it.format(e.to) }
    val p = panel(e.title, listOf("$day, $hours", e.place, e.list, e.about.take(4000)).filter { it.isNotEmpty() }.joinToString("\n\n")); if (e.id > 0) p.key(t("OPEN IN THE CALENDAR APP")) { go(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id)).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.from).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.to)) }
    if (e.place.isNotEmpty()) p.key(t("SHOW ON THE MAP")) { go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(e.place)))) }; p.shut() }
fun HomeActivity.person(x: Person) { val p = panel(x.name, x.source); fun kind(k: String) = when (k) { "cell" -> t("MOBILE"); "home" -> t("PRIVATE"); "work" -> t("WORK"); "fax" -> "FAX"; else -> "" }
    for ((n, k) in x.phones) { p.key((t("CALL") + " " + n + "  " + kind(k)).trim(), look.o) { go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))) }; if (k == "cell" || k.isEmpty()) p.key(t("MESSAGE") + " " + n, look.l) { go(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null))) } }
    for (m in x.mails) p.key(m, look.b) { go(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", m, null))) }; p.shut() }
fun HomeActivity.mark(x: Task, done: Boolean) { if (done) ticked += x.id else ticked -= x.id; refresh()
    work({ if (x.id.startsWith("dav:")) runCatching { cloud.mark(x.id.removePrefix("dav:"), done) }.exceptionOrNull() else if (local.mark(x.id, done)) null else IllegalStateException() }) { e -> if (e == null) beep("ok") else { if (done) ticked -= x.id else ticked += x.id; beep("denied"); say(t(if (e is Cloud.Clash) "THE TASK WAS CHANGED ELSEWHERE. READ AGAIN." else "THE TASK COULD NOT BE CHANGED")); refresh() } } }
fun HomeActivity.newTask() { val p = panel(t("NEW TASK")); val f = p.ask(t("WHAT IS TO BE DONE?")); fun add(what: () -> Boolean) { work({ runCatching(what).getOrDefault(false) }) { ok -> beep(if (ok) "ok" else "denied"); if (ok) load(true) else say(t("THE TASK COULD NOT BE SAVED")) } }
    fun title() = f.text.toString().trim().also { if (it.isEmpty()) beep("denied") }
    if (cloud.on) for ((path, name) in kept?.lists.orEmpty()) p.key(t("INTO %s", name)) { title().takeIf { it.isNotEmpty() }?.let { s -> add { cloud.add(path, s); true } } }; if (local.canAdd()) p.key(t("INTO %s", "Tasks.org")) { title().takeIf { it.isNotEmpty() }?.let { s -> add { local.add(s) } } }; p.shut() }

fun HomeActivity.connect() { val p = panel("NEXTCLOUD", t("Calendars, tasks and contacts come directly from your server. Tasks can be ticked and added; nothing else is changed there.")); val f = p.ask(t("ADDRESS OF THE SERVER"), cloud.server, web = true)
    fun with(then: (String) -> Unit) { val s = Cloud.address(f.text.toString()); if (s == null) { beep("denied"); say(t("THIS IS NOT AN ADDRESS WITH ENCRYPTION (HTTPS)")) } else { p.dismiss(); then(s) } }
    p.key(t("CONFIRM IN THE BROWSER"), stay = true) { with(::knock) }.key(t("NAME AND PASSWORD"), stay = true) { with(::password) }.shut() }
private fun HomeActivity.password(s: String) { val q = panel(t("NAME AND PASSWORD"), t("Your normal password is changed at once into one that is valid only for this app; it is not kept. With a second step at sign-in, create an app password in Nextcloud first (Settings, Security, “Create new app password”) and use that one.")); val n = q.ask(t("NAME")); val w = q.ask(t("PASSWORD OR APP PASSWORD"), secret = true)
        q.key(t("CONNECT")) { val name = n.text.toString().trim(); val word = w.text.toString().trim(); enter { cloud.enter(s, name, word) } }.shut() }
private fun HomeActivity.enter(how: () -> Unit) { say(t("CONNECTING…")); work({ runCatching(how).exceptionOrNull() }) { e -> if (e == null) connected() else { beep("denied"); say(t(if (e is Cloud.Denied) "THE SERVER DOES NOT ACCEPT THAT" else "NO CONNECTION")) } } }
private fun HomeActivity.connected() { beep("ok"); trouble = ""; load(true) }
private fun HomeActivity.knock(server: String) { say(t("CONNECTING…")); work({ runCatching { cloud.knock(server) } }) { r -> val e = r.getOrNull(); if (e == null) { beep("denied"); return@work say(t("NO CONNECTION")) }
    var over = false; val p = panel(t("CONFIRM IN THE BROWSER"), t("Press the large “Log in” there and then “Grant access”. Do not use “Alternative log in using app password”: it takes only ready app passwords and refuses your normal one. This screen goes on by itself.")); p.key(t("START AGAIN IN THE BROWSER")) { knock(server) }.key(t("NAME AND PASSWORD HERE")) { password(server) }; p.setOnDismissListener { over = true }; p.shut(); go(Intent(Intent.ACTION_VIEW, Uri.parse(e.login)))
    val end = System.currentTimeMillis() + 20 * 60000; fun again() { main.postDelayed({ if (!over && System.currentTimeMillis() < end) work({ runCatching { cloud.answered(e) } }) { a -> if (a.getOrNull() == true) { if (p.isShowing) p.dismiss(); connected() } else if (a.exceptionOrNull() is Cloud.Denied) { p.dismiss(); beep("denied"); say(t("THE SERVER DOES NOT ACCEPT THAT")) } else again() } }, 2500) }; again() } }

fun HomeActivity.sounds() { val n = theirs; panel(t("COMMUNITY SOUNDS"), t("The sounds of the series, loaded from the sites of the community; they are not part of this app. If AwayTeamKit on this device has them already, they are taken from there and not loaded again.") + "\n\n" + t("Only for personal use: the rights belong to their owners.")).apply { key(t(if (n > 0) "LOAD WHAT IS MISSING" else "LOAD")) { loadSounds() }; if (n > 0) key(t("DELETE, USE THE APP'S OWN SOUNDS")) { work({ records.clear() }) { freshSounds(); beep("ok"); refresh() } } }.shut() }
fun HomeActivity.newSounds() { panel(t("COMMUNITY SOUNDS"), t("The list of sounds has changed with this version. Load the new ones?")).key(t("LOAD")) { set.asked = Community.STAMP; loadSounds() }.key(t("NOT NOW")) { set.asked = Community.STAMP }.show() }
var percent = -1; private set
private fun HomeActivity.loadSounds() { if (percent >= 0) return; percent = 0; refresh(); work({ runCatching { records.download(auto = true) { v -> if (v != percent) { percent = v; main.post { if (page == Page.SETUP) refresh() } } } }.getOrNull() }) { r -> percent = -1; freshSounds(); beep(if (r == null) "denied" else "ok"); if (r == null) say(t("NO CONNECTION")) else if (r.isNotEmpty()) say(t("NOT AVAILABLE: %s", r.size)); refresh() } }

fun HomeActivity.isHome(): Boolean = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
/** Asks Android for the place of the Home app; the user decides there, and can change it back in the same place. */
fun HomeActivity.becomeHome() { if (SDK_INT >= 29 && !isHome()) { val r = getSystemService(RoleManager::class.java); if (r != null && r.isRoleAvailable(RoleManager.ROLE_HOME)) { @Suppress("DEPRECATION") startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME), 9); return } }; if (runCatching { startActivity(Intent(ACTION_HOME_SETTINGS)) }.isFailure) go(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }
fun HomeActivity.welcome() { panel(t("WELCOME ABOARD"), t("PADDLauncher is a Home screen in the look of a PADD. Hold an app to make it a favourite or to put it into a folder. You can go back to your old Home screen at any time: Setup, Home app.")).key(t("USE AS HOME SCREEN")) { set.welcomed = true; becomeHome() }.key(t("LOOK AROUND FIRST")) { set.welcomed = true }.show() }

fun HomeActivity.saveCopy(u: Uri) = work({ runCatching { contentResolver.openOutputStream(u, "wt")!!.use { it.write(layout.json(catalog.own).toString(1).toByteArray()) } }.isSuccess }) { beep(if (it) "ok" else "denied"); say(t(if (it) "SAVED" else "THE FILE COULD NOT BE WRITTEN")) }
fun HomeActivity.readCopy(u: Uri) = work({ runCatching { Layout.read(contentResolver.openInputStream(u)!!.use { it.atMost(500_000) }.decodeToString(), catalog.own) }.getOrNull() }) { n -> if (n == null) { beep("denied"); say(t("THIS IS NOT A COPY OF AN ARRANGEMENT")) } else { val gone = n.used().filter { catalog[it] == null }
    panel(t("USE THIS ARRANGEMENT?"), t("Favourites: %s", n.pins.filterNotNull().joinToString { n.labels[it] ?: name(it) }) + "\n\n" + t("Folders: %s", n.folders.joinToString { "${it.title} (${it.apps.size})" }) + (if (gone.isEmpty()) "" else "\n\n" + t("Not on this device: %s", gone.joinToString { n.labels[it] ?: name(it) })) + "\n\n" + t("The present favourites and folders are replaced.")).key(t("USE IT")) { layout = n; beep("ok"); dress(); keep(); rebuild() }.shut() } }
fun HomeActivity.file(action: String, n: Int) { @Suppress("DEPRECATION") try { startActivityForResult(Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType(if (n == HomeActivity.SAVE) "application/json" else "*/*").putExtra(Intent.EXTRA_TITLE, "padd-arrangement.json"), n) } catch (e: android.content.ActivityNotFoundException) { beep("denied"); say(t("NO APP ON THIS DEVICE CAN DO THAT")) } }

fun HomeActivity.about() = panel("PADDLAUNCHER ${BuildConfig.VERSION_NAME}", t("Created by RPGtMate. Free software under the MIT licence.") + "\n\nhttps://github.com/RPGtMate/AwayTeamKit\n\n" + t("An unofficial fan project, not connected with or approved by the owners of Star Trek. Star Trek and all related marks belong to CBS Studios Inc. and Paramount.") + "\n\n" + t("Nothing you see here is sent to the maker of this app. Position, Wi-Fi name and places stay on this device. It speaks only with your Nextcloud, with GitHub for updates, and with the sound sites when you load sounds.")).key(t("RIGHTS AND LICENCES")) { val q = panel(t("RIGHTS AND LICENCES")); for (n in assets.list("legal").orEmpty().sorted()) q.key(n.substringAfter(' ').removeSuffix(".txt")) { panel(n.substringAfter(' ').removeSuffix(".txt"), assets.open("legal/$n").bufferedReader().use { it.readText() }).shut() }; q.shut() }.key("GITHUB") { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RPGtMate/AwayTeamKit"))) }.shut()


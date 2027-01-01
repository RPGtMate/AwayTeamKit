package tricorder

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Build.VERSION.SDK_INT
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS

// The keys at the left, the state of the ship, and the setup with its sections.

enum class Section(val title: String, val about: String) { HOME("HOME SCREEN", "HOME APP, WALL MODE, READOUTS"), KEYS("LEFT KEYS", "ADD, CHANGE AND SORT THE KEYS AT THE LEFT"), LOOK("LOOK AND SIZE", "ERA, LANGUAGE, VIEW FOR PHONE OR TABLET, SIZE, ICONS"), SOUND("SOUNDS", "BUTTON SOUNDS, COMMUNITY SOUNDS"), KIT("AWAYTEAMKIT", "TRICORDER, CHARACTERS, DICE, NOTES"), PLACES("PLACES", "ANOTHER VIEW AT HOME, AT WORK, ON THE WAY"), ACCOUNTS("ACCOUNTS", "NEXTCLOUD, CALENDARS, CONTACTS, TASKS"), RIGHTS("PERMISSIONS", "WHAT THIS APP MAY READ, AND WHAT FOR"), COPY("ARRANGEMENT", "SAVE OR USE A COPY"), APP("THIS APP", "UPDATES, RIGHTS, SETTINGS OF THE DEVICE") }
/** Where the project is to be had. */
const val PROJECT = "https://github.com/RPGtMate/AwayTeamKit"
/** Pages of AwayTeamKit by the names that it knows. */
private val CREW = listOf("DEVICE" to ("TRICORDER" to "SCANS WITH THE SENSORS OF THIS DEVICE"), "CREW" to ("CHARACTERS" to "SHEETS AND CREATOR FOR STAR TREK ADVENTURES"), "DICE" to ("DICE" to "TASKS, CHALLENGE DICE"), "NOTES" to ("NOTES" to ""), "READER" to ("READER" to "TEXTS AND MARKDOWN FILES"), "WEB" to ("WEB" to ""), "SCANS" to ("SCANS" to "RECORDED SCANS"))
fun HomeActivity.crew(): List<Row> = if (!kit) listOf(wanted()) else CREW.mapIndexed { i, (k, n) -> Row(t(n.first), if (n.second.isEmpty()) "" else t(n.second), look.pills[i % 6]) { beep("open"); if (!Joint.cross(this, k)) beep("denied") } } + Row("AWAYTEAMKIT", t(if (joined) "WORKS AS A PART OF THIS APP" else "CAN WORK AS A PART OF THIS APP"), look.s, end = "…", endPress = { setup(Section.KIT) }) { setup(Section.KIT) }
/** Shown as long as AwayTeamKit is not on the device. */
private fun HomeActivity.wanted() = Row(t("TO ADD RPG TOOLS, INSTALL AWAYTEAMKIT"), t("TRICORDER, CHARACTERS, DICE, NOTES") + "  ·  " + PROJECT.removePrefix("https://"), look.y, end = t("OPEN"), endPress = { go(Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT))) }) { go(Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT))) }
/** Becomes one with AwayTeamKit, or goes apart. */
private fun HomeActivity.kitRows(): List<Row> { if (!kit) return listOf(wanted()); val p = look; if (!Joint.here(this)) return listOf(Row(t("AWAYTEAMKIT IS TOO OLD"), t("UPDATE IT TO 0.10.0 OR NEWER; THEN BOTH CAN WORK AS ONE"), p.y, end = t("OPEN"), endPress = { Joint.cross(this, "SETUP") }) { Joint.cross(this, "SETUP") })
    fun join(theirs: Boolean) = Joint.join(this, theirs) { ok -> main.post { if (!isDestroyed) { if (twin()) dress(); beep(if (ok) "ok" else "denied"); if (!ok) say(t("THE OTHER APP DID NOT ANSWER")); rebuild() } } }
    val ask = { panel(t("WORK AS ONE"), t("Both apps then have the same settings, and its pages open like pages of this app. Whose settings shall both have?")).key(t("THOSE OF THIS APP")) { join(false) }.key(t("THOSE OF AWAYTEAMKIT")) { join(true) }.shut(); Unit }; val flip = { if (joined) { Joint.part(this); twin(); beep("close"); rebuild() } else ask() }
    return listOf(Row(t("WORK AS ONE"), t("THE SAME SETTINGS, AND NO VISIBLE CHANGE FROM ONE TO THE OTHER"), p.o, end = t(if (joined) "ON" else "OFF"), endPress = flip) { flip() }) + if (!joined) emptyList() else listOf("era" to "THE SAME ERA", "sound" to "THE SAME SOUND SWITCH", "language" to "THE SAME LANGUAGE", "light" to "THE SAME BRIGHTNESS").mapIndexed { i, (k, n) -> val on = Joint.shares(this, k); val f = { Joint.share(this, k, !on); if (twin()) dress(); beep("ok"); rebuild() }; Row(t(n), color = p.pills[(i + 1) % 6], end = t(if (on) "ON" else "OFF"), endPress = f) { f() } } }
enum class Frame(val title: String) { AUTO("BY THE SCREEN"), PHONE("PHONE"), TABLET("TABLET") }
val SIZES = listOf(70, 80, 90, 100, 115, 130)

// --- keys at the left
val DEEDS = listOf("do:WALL" to "WALL", "do:SEARCH" to "SEARCH APPS", "do:TORCH" to "TORCH", "do:VOLUME" to "VOLUME", "do:LINK" to "WI-FI", "do:KIT" to "TRICORDER")
/** What can become a key, without apps. */
private fun HomeActivity.offers() = Page.entries.filter { it != Page.SETUP && (it != Page.CREW || kit) }.map { "page:${it.name}" } + DEEDS.map { it.first }.filter { it != "do:TORCH" || status.hasTorch }.filter { it != "do:KIT" || kit } + layout.folders.map { "folder:${it.id}" }
fun HomeActivity.keyName(k: String): String { val v = k.substringAfter(':'); return when (k.substringBefore(':')) { "page" -> Page.entries.firstOrNull { it.name == v }?.let { t(it.title) }; "part" -> t(Section.valueOf(v).title); "folder" -> layout.folders.firstOrNull { "${it.id}" == v }?.title; "app" -> name(v); else -> DEEDS.firstOrNull { it.first == k }?.let { t(it.second) } } ?: "—" }
fun HomeActivity.keyOn(k: String) = when (k) { "do:WALL" -> wall; "do:TORCH" -> status.torch; else -> if (folder != null) k == "folder:${folder!!.id}" else if (page == Page.SETUP) k == "part:${part?.name}" else k == "page:${page.name}" }
fun HomeActivity.keyPress(k: String) { val v = k.substringAfter(':'); when (k.substringBefore(':')) { "page" -> show(Page.entries.firstOrNull { it.name == v && it != Page.SETUP } ?: Page.SYSTEMS); "part" -> setup(Section.valueOf(v)); "app" -> open(v); "folder" -> layout.folders.firstOrNull { "${it.id}" == v }?.let { enter(it) }
    else -> when (v) { "WALL" -> { wall(!wall); rebuild() }; "SEARCH" -> { show(Page.APPS); seek() }; "TORCH" -> torch(); "VOLUME" -> volume(); "LINK" -> go(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)); "KIT" -> if (!Joint.cross(this, "DEVICE")) beep("denied") } } }
private fun HomeActivity.torch() { if (!status.torch(!status.torch)) { beep("denied"); say(t("THE LAMP IS IN USE OR MISSING")) }; rebuild() }
private fun HomeActivity.volume() { volumeControlStream = android.media.AudioManager.STREAM_MUSIC; (getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager).adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_SAME, android.media.AudioManager.FLAG_SHOW_UI) }
/** Writes the order down; from then on it is the user's own. */
private fun HomeActivity.keys(change: (MutableList<String>) -> Unit) { val l = side.toMutableList(); change(l); layout.keys.clear(); layout.keys += l.distinct().take(MOST); beep("ok"); keep(); rebuild() }
/** Without this key nobody could get to the setup any more. */
private const val STAYS = "page:SYSTEMS"
fun HomeActivity.keyMenu(k: String) { if (k.startsWith("part:") || page == Page.SETUP || folder != null) return; val l = side; val i = l.indexOf(k); val p = panel(keyName(k), t("KEY %s AT THE LEFT", i + 1) + if (k == STAYS) ". " + t("It stays, because the setup is reached through it.") else "")
    if (i > 0) p.key(t("MOVE UP")) { keys { it.removeAt(i); it.add(i - 1, k) } }; if (i < l.size - 1) p.key(t("MOVE DOWN")) { keys { it.removeAt(i); it.add(i + 1, k) } }
    if (k != STAYS) p.key(t("PUT SOMETHING ELSE HERE")) { pickKey { n -> keys { it[i] = n } } }; if (l.size < MOST) p.key(t("ADD A KEY BELOW")) { pickKey { n -> keys { it.add(i + 1, n) } } }; if (k != STAYS && l.size > 2) p.key(t("REMOVE THIS KEY")) { keys { it.remove(k) } }; p.key(t("ALL LEFT KEYS")) { setup(Section.KEYS) }.shut() }
private fun HomeActivity.pickKey(then: (String) -> Unit) { val p = panel(t("WHAT SHALL THE KEY DO?")); val now = side; p.key(t("OPEN AN APP…")) { choose(t("OPEN AN APP…")) { a -> then("app:$a") } }; for (k in offers()) if (k !in now) p.key(keyName(k)) { then(k) }; p.shut() }
private fun HomeActivity.keyRows(): List<Row> { val p = look; val l = side; val o = mutableListOf(Row(t("HOLD ANY KEY AT THE LEFT TO CHANGE IT, OR DO IT HERE"), head = true))
    l.forEachIndexed { i, k -> o += Row("${i + 1}  " + keyName(k), t(when (k.substringBefore(':')) { "app" -> "APP"; "folder" -> "FOLDER"; "do" -> "SWITCH"; else -> "PAGE" }), p.pills[i % 6], end = if (i > 0) t("UP") else "", endPress = if (i > 0) ({ keys { it.removeAt(i); it.add(i - 1, k) } }) else null) { keyMenuHere(k) } }
    if (l.size < MOST) o += Row(t("ADD A KEY"), t("A PAGE, A FOLDER, A SWITCH OR AN APP; UP TO %s", MOST), p.y, end = "+") { pickKey { n -> keys { it += n } } }; if (layout.keys.isNotEmpty()) o += Row(t("AS IT WAS AT FIRST"), color = p.r) { layout.keys.clear(); beep("ok"); keep(); rebuild() }; return o }
private fun HomeActivity.keyMenuHere(k: String) { val at = part; page = Page.HOME; keyMenu(k); page = Page.SETUP; part = at }

// --- readouts
fun HomeActivity.readout(i: Int) { val p = panel(t("WHICH READOUT SHALL BE HERE?"), t("Now: %s", t(readouts[i].title))); for (r in Readout.entries) if (r !in readouts && status.has(r)) p.key(t(r.title)) { set.readouts = readouts.toMutableList().also { it[i] = r }; beep("ok"); rebuild(); senses(); if (r.located) located(t("For this the app needs your position. It stays on this device.")) { status.locate(true) } }; p.shut() }
/** Asks for the permission, if it is missing, after saying why; then for the switch of the device. */
fun HomeActivity.located(why: String, then: () -> Unit) { fun on() { if (status.switchedOn) then() else panel(t("LOCATION IS SWITCHED OFF"), t("Android gives the name of the Wi-Fi and the position only while the location of the device is on.")).key(t("OPEN THE SETTINGS")) { go(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }.shut() }
    if (status.may || SDK_INT < 23) return on(); panel(t("LOCATION"), why).key(t("ALLOW")) { ask(Status.FINE, Status.COARSE) { if (status.may) on() } }.shut(t("NOT NOW")) }
/** Android does not ask again after two refusals. */
fun HomeActivity.closed() { panel(t("NOT ALLOWED"), t("Android does not ask again. The permission can be given in the settings of this app.")).key(t("OPEN THE SETTINGS")) { details() }.shut() }
private fun HomeActivity.details() { go(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }

fun HomeActivity.systems(): List<Row> { val p = look; val o = mutableListOf<Row>(); val set = { setup(if (wide) Section.HOME else null) }
    o += Row(t("SETUP"), t("LOOK, KEYS, PLACES, ACCOUNTS, PERMISSIONS, SOUNDS"), p.o, end = t("OPEN"), endPress = set, press = set)
    if (!kit) o += wanted()
    o += Row(t("CONTROLS"), head = true); if (status.hasTorch) o += Row(t("TORCH"), color = p.y, end = t(if (status.torch) "ON" else "OFF"), endPress = { torch() }) { torch() }; o += Row(t("WALL MODE"), color = p.l, end = t(if (wall) "ON" else "OFF"), endPress = { wall(!wall); rebuild() }) { wall(!wall); rebuild() }; o += Row(t("VOLUME"), color = p.b, end = "…") { volume() }
    for ((n, a) in listOf("WI-FI" to android.provider.Settings.ACTION_WIFI_SETTINGS, "BLUETOOTH" to android.provider.Settings.ACTION_BLUETOOTH_SETTINGS, t("SCREEN") to android.provider.Settings.ACTION_DISPLAY_SETTINGS)) o += Row(n, color = p.s, end = "…") { go(Intent(a)) }
    o += Row(t("STATE OF THE SHIP"), head = true); var i = 0; for (r in Readout.entries) if (status.has(r)) { val v = status.value(r); val to = status.page(r); val closed = (r.located || r == Readout.LINK) && !status.may && SDK_INT >= 23
        o += Row(t(r.title) + "   " + v, if (closed) t(if (r == Readout.LINK) "THE NAME OF THE WI-FI NEEDS THE LOCATION" else "NEEDS THE LOCATION") else "", p.pills[i++ % 6], end = if (closed) t("ALLOW") else "", endPress = { located(t("Android hides the name of the Wi-Fi and the position behind this permission. Both stay on this device.")) { status.locate(true) } }, press = if (r == Readout.PLACE) ({ setup(Section.PLACES) }) else to?.let { { go(it); Unit } }) }
    return o }

// --- setup
fun HomeActivity.setup(): List<Row> { val p = look; val yes = { b: Boolean -> t(if (b) "ON" else "OFF") }; val o = mutableListOf<Row>()
    fun flip(name: String, about: String, c: Int, on: Boolean, press: () -> Unit) { o += Row(name, about, c, end = yes(on), endPress = press, press = press) }; fun more(name: String, about: String, c: Int, end: String, press: () -> Unit) { o += Row(name, about, c, end = end, endPress = press, press = press) }
    when (part) {
        null -> for ((i, x) in Section.entries.withIndex()) o += Row(t(x.title), t(x.about), p.pills[i % 6]) { setup(x) }
        Section.HOME -> { more(t("HOME APP"), t(if (isHome()) "PADDLAUNCHER OPENS WITH THE HOME KEY. PRESS TO CHOOSE ANOTHER ONE." else "ANOTHER APP OPENS WITH THE HOME KEY"), p.o, t(if (isHome()) "CHANGE" else "USE THIS")) { becomeHome() }; flip(t("WALL MODE"), t("FULL SCREEN, AND THE SCREEN STAYS ON WHILE THIS PANEL IS OPEN"), p.l, wall) { wall(!wall); rebuild() }
            o += Row(t("READOUTS ON THE HOME SCREEN"), head = true); readouts.forEachIndexed { i, r -> more(t(r.title), status.value(r), p.pills[i], t("CHANGE")) { readout(i) } } }
        Section.KEYS -> return keyRows()
        Section.LOOK -> { val own = places.firstOrNull { it.spot == here }?.era != null; more(t("ERA"), if (own) t("BELONGS TO THIS PLACE: %s", nameOf(here!!)) else t("COLOURS, KEYS AND SOUNDS"), p.p, t(era.title)) { eras { era(it) } }
            more(t("LANGUAGE"), "", p.s, Words.NAMES.firstOrNull { it.first == set.language }?.second ?: t("AS THE DEVICE")) { val q = panel(t("LANGUAGE")); q.key(t("AS THE DEVICE")) { language("") }; for ((c, n) in Words.NAMES) q.key(n) { language(c) }; q.shut() }
            more(t("VIEW"), t("TABLET: MORE BESIDE EACH OTHER. PHONE: ONE COLUMN. BY THE SCREEN: WHAT FITS."), p.o, t(set.frame.title)) { val q = panel(t("VIEW")); for (f in Frame.entries) q.key(t(f.title)) { set.frame = f; beep("ok"); rebuild() }; q.shut() }
            more(t("SIZE"), t("SMALLER: MORE KEYS AND LINES ON THE SCREEN"), p.l, "${set.size} %") { val q = panel(t("SIZE")); for (s in SIZES) q.key("$s %") { set.size = s; beep("ok"); rebuild() }; q.shut() }; flip(t("OWN TOP ROW"), t("TIME, NETWORK AND BATTERY IN THE LOOK OF THE ERA, AROUND THE CAMERA. ANDROID'S ROW WITH THE NOTIFICATIONS COMES WHEN YOU PULL IT DOWN."), p.y, set.roof) { roof(!set.roof) }; flip(t("ICONS OF THE APPS"), "", p.b, set.icons) { set.icons = !set.icons; refresh() } }
        Section.SOUND -> { flip(t("BUTTON SOUNDS"), "", p.s, set.sound) { sound(!set.sound) }; o += Row(t("COMMUNITY SOUNDS"), if (percent >= 0) t("LOADING…") + " $percent %" else if (theirs > 0) t("ON THIS DEVICE: %s", theirs) else t("THE APP'S OWN SOUNDS ARE USED"), p.y, end = if (percent >= 0) "" else "…", endPress = { sounds() }) { if (percent < 0) sounds() } }
        Section.PLACES -> return placeRows(); Section.KIT -> return kitRows()
        Section.ACCOUNTS -> { val off = { panel("NEXTCLOUD", cloud.server).key(t("READ AGAIN")) { load(true) }.key(t("DISCONNECT")) { work({ cloud.leave() }) { kept = null; ticked.clear(); trouble = ""; beep("close"); gather() } }.shut() }; more("NEXTCLOUD", if (cloud.on) trouble.ifEmpty { cloud.server.substringAfter("://") } else t("NOT CONNECTED"), p.b, if (cloud.on) "…" else t("CONNECT")) { if (cloud.on) off() else connect() }
            rights(listOf(1, 2, 3), o) }
        Section.RIGHTS -> { allowAll(o); o += Row(t("EACH ONE IS FREE: WITHOUT IT ONLY THE THING NAMED HERE IS MISSING"), head = true); rights(listOf(0, 1, 2, 3, 4), o) }
        Section.COPY -> { o += Row(t("SAVE A COPY"), t("FAVOURITES, FOLDERS AND LEFT KEYS AS A FILE"), p.o) { file(Intent.ACTION_CREATE_DOCUMENT, HomeActivity.SAVE) }; o += Row(t("USE A COPY"), color = p.p) { file(Intent.ACTION_OPEN_DOCUMENT, HomeActivity.READ) } }
        Section.APP -> { if (BuildConfig.UPDATES.isNotEmpty()) { flip(t("CHECK FOR UPDATES AUTOMATICALLY"), t("WHEN YOU OPEN THE PANEL, AT MOST EVERY SIX HOURS"), p.s, set.updates) { set.updates = !set.updates; refresh() }; o += Row(t("LOOK FOR AN UPDATE NOW"), t("VERSION %s", BuildConfig.VERSION_NAME) + "  ·  " + t("OR PULL THE SETUP DOWN"), p.y) { update(true) } }
            o += Row(t("SETTINGS OF THE DEVICE"), "${Build.MODEL}, ANDROID ${Build.VERSION.RELEASE}", p.l) { go(Intent(android.provider.Settings.ACTION_SETTINGS)) }; o += Row(t("ABOUT AND RIGHTS"), color = p.r) { about() } } }
    return o }
fun HomeActivity.eras(none: (() -> Unit)? = null, then: (Era) -> Unit) { val q = panel(t("ERA")); if (none != null) q.key(t("AS USUAL")) { none() }; for (e in Era.BY_YEAR) q.key(t(e.title), PALETTES.getValue(e).o) { then(e) }; q.shut() }
/** Above them, as long as one is missing: Android asks for all of them, one after the other. The right to install has a page of its own and comes last. */
private fun HomeActivity.allowAll(o: MutableList<Row>) { val open = buildList { if (!status.may) { add(Status.FINE); add(Status.COARSE) }; for (x in listOf(Local.CALENDAR, Local.CONTACTS)) if (!local.may(x)) add(x); if (local.has(Local.TASKS_ORG) && !local.may(Local.ORG[0])) addAll(Local.ORG); if (local.has(Local.OPEN_TASKS) && !local.may(Local.OPEN[0])) addAll(Local.OPEN) }
    val install = SDK_INT >= 26 && BuildConfig.UPDATES.isNotEmpty() && !packageManager.canRequestPackageInstalls(); if (open.isEmpty() && !install) return
    val go = { ask(*open.toTypedArray()) { ok -> if (Status.FINE in open && status.may) status.locate(true); if (ok && install && SDK_INT >= 26) go(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", packageName, null))) } }
    o += Row(t("ALLOW ALL"), t("ANDROID ASKS FOR EACH ONE, ONE AFTER THE OTHER"), look.o, end = t("ALLOW"), endColor = look.y, endPress = go, press = go) }
/** One line for each permission: what it is for, and whether it is given. */
private fun HomeActivity.rights(which: List<Int>, o: MutableList<Row>) { val p = look; fun one(name: String, why: String, c: Int, on: Boolean, press: () -> Unit) { val go = if (on) ({ details() }) else press; o += Row(name, why, c, end = t(if (on) "ON" else "ALLOW"), endColor = if (on) p.l else p.y, endPress = go, press = go) }
    for (n in which) when (n) { 0 -> one(t("LOCATION"), t("NAME OF THE WI-FI, PLACES, POSITION, SUNRISE. ONLY WHILE THIS PANEL IS OPEN; NOTHING IS SENT."), p.o, status.may) { ask(Status.FINE, Status.COARSE) { status.locate(true) } }
        1 -> one(t("CALENDARS OF THIS DEVICE"), t("GOOGLE AND ALL OTHER ACCOUNTS THAT THIS DEVICE SYNCS"), p.b, local.may(Local.CALENDAR)) { ask(Local.CALENDAR) { } }; 2 -> one(t("CONTACTS OF THIS DEVICE"), t("GOOGLE AND ALL OTHER ACCOUNTS THAT THIS DEVICE SYNCS"), p.p, local.may(Local.CONTACTS)) { ask(Local.CONTACTS) { } }
        3 -> { if (local.has(Local.TASKS_ORG)) one("TASKS.ORG", t("ITS LISTS, WITH GOOGLE TASKS IF THAT APP SYNCS THEM"), p.l, local.may(Local.ORG[0])) { ask(*Local.ORG) { } }; if (local.has(Local.OPEN_TASKS)) one("OPENTASKS", t("ITS LISTS"), p.l, local.may(Local.OPEN[0])) { ask(*Local.OPEN) { } } }
        4 -> if (SDK_INT >= 26 && BuildConfig.UPDATES.isNotEmpty()) one(t("INSTALL UPDATES"), t("NEW VERSIONS OF THIS APP"), p.s, packageManager.canRequestPackageInstalls()) { go(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", packageName, null))) } } }

// --- places
private fun HomeActivity.recognised(x: Place) = if (x.spot == Spot.AWAY) "" else listOfNotNull(x.wifi.takeIf { it.isNotEmpty() }?.let { "WI-FI " + it.joinToString() }, x.fix?.let { t("%s M AROUND", x.radius) }).joinToString("  ·  ").ifEmpty { t("NOT SET YET") }
private fun HomeActivity.looks(x: Place) = listOfNotNull(x.era?.let { t(it.title) }, if (x.own) t("OWN FAVOURITES") else null, x.sound?.let { t(if (it) "WITH SOUND" else "SILENT") }, x.wall?.let { t("WALL") + " " + t(if (it) "ON" else "OFF") }, x.page?.let { t(it.title) }).joinToString("  ·  ").ifEmpty { t("AS USUAL") }
private fun HomeActivity.placeRows(): List<Row> { val p = look; val o = mutableListOf<Row>(); val hand = set.stay.isNotEmpty(); val pick = { val q = panel(t("WHERE ARE YOU?")); q.key(t("FIND OUT BY ITSELF")) { set.stay = ""; status.locate(true); arrive(true) }; for (x in places) if (x.on) q.key(nameOf(x.spot)) { set.stay = x.spot.name; arrive(true) }; q.shut(); Unit }
    o += Row(t("NOW: %s", here?.let(::nameOf) ?: t("UNKNOWN SECTOR")), t(if (hand) "CHOSEN BY HAND" else "FOUND BY WI-FI OR POSITION, WHILE THIS PANEL IS OPEN"), p.y, end = t("CHANGE"), endPress = pick, press = pick); o += Row(t("EACH PLACE CAN HAVE A VIEW OF ITS OWN"), head = true)
    places.forEachIndexed { i, x -> val flip = { if (!x.on && !x.known) here(x) else { x.on = !x.on; beep("ok"); settle() } }; o += Row(nameOf(x.spot), listOf(t(x.spot.about), recognised(x), looks(x)).filter { it.isNotEmpty() }.joinToString("  ·  "), p.pills[i % 6], end = t(if (x.on) "ON" else "OFF"), endColor = if (x.on) p.o else p.dim, endPress = flip) { place(x) } }; return o }
/** Learns the Wi-Fi and the position of this moment. */
private fun HomeActivity.here(x: Place) = located(t("To know this place again the app remembers the name of its Wi-Fi and its position. Both stay on this device.")) { say(t("SEARCHING…")); status.locate(true) { l -> val w = status.ssid(); if (w == null && l == null) { beep("denied"); say(t("NEITHER WI-FI NOR POSITION WAS FOUND")) } else { for (y in places) if (w != null) y.wifi -= w; if (w != null) x.wifi += w; if (l != null) x.fix = Fix(l.latitude, l.longitude); x.on = true; beep("ok"); settle(); say(nameOf(x.spot) + ": " + recognised(x)) } } }
private fun HomeActivity.place(x: Place) { val p = panel(nameOf(x.spot), t(x.spot.about) + "\n" + recognised(x)); fun done() { beep("ok"); settle(); place(x) }; val flag = { b: Boolean? -> if (b == null) t("AS USUAL") else t(if (b) "ON" else "OFF") }; fun next(b: Boolean?) = when (b) { null -> true; true -> false; else -> null }
    p.key(t(if (x.on) "SWITCH OFF" else "SWITCH ON")) { if (!x.on && !x.known) here(x) else { x.on = !x.on; done() } }
    if (x.spot != Spot.AWAY) { p.key(t("THIS PLACE IS HERE")) { here(x) }; if (x.fix != null) p.key(t("AROUND: %s M", x.radius)) { x.radius = listOf(100, 200, 500, 1000, 3000).let { it[(it.indexOf(x.radius) + 1) % it.size] }; done() }; if (x.known) p.key(t("FORGET WHERE IT IS")) { x.wifi.clear(); x.fix = null; x.on = false; done() } }
    p.key(t("ERA") + ": " + (x.era?.let { t(it.title) } ?: t("AS USUAL"))) { eras({ x.era = null; done() }) { x.era = it; done() } }.key(t("FAVOURITES") + ": " + t(if (x.own) "ITS OWN" else "AS USUAL")) { x.own = !x.own; if (x.own && x.spot.name !in layout.places) { layout.places[x.spot.name] = layout.base.copyOf(); keep() }; done() }
        .key(t("SOUNDS") + ": " + flag(x.sound)) { x.sound = next(x.sound); done() }.key(t("WALL MODE") + ": " + flag(x.wall)) { x.wall = next(x.wall); done() }.key(t("FIRST PAGE") + ": " + (x.page?.let { t(it.title) } ?: t("AS USUAL"))) { val q = panel(t("FIRST PAGE")); q.key(t("AS USUAL")) { x.page = null; done() }; for (g in Page.entries) if (g != Page.SETUP && g != Page.HOME) q.key(t(g.title)) { x.page = g; done() }; q.shut() }
        .key(t("RENAME")) { val q = panel(t("RENAME")); val f = q.ask(t("NAME"), nameOf(x.spot)); q.key(t("KEEP")) { x.name = f.text.toString().trim().take(40).takeIf { it != t(x.spot.title) }.orEmpty(); done() }.shut() }.shut() }

// --- folders by kind
fun HomeActivity.sortApps() { say(t("READING…")); work({ catalog.kinds() }) { all -> val now = layout.folders.map { it.title.lowercase() }; val new = all.filter { (n, a) -> a.size > 1 && t(n).lowercase() !in now }; if (new.isEmpty()) { beep("denied"); return@work say(t("THE APPS DO NOT SAY WHAT THEY ARE FOR")) }
    panel(t("SORT MY APPS"), new.entries.joinToString("\n") { (n, a) -> t(n) + ": " + a.joinToString { name(it) } } + "\n\n" + t("Folders that are there already are not touched.")).key(t("MAKE THESE FOLDERS")) { for ((n, a) in new) layout.folders += Folder((layout.folders.maxOfOrNull { it.id } ?: 0) + 1, t(n), a.toMutableList()); beep("ok"); keep(); rebuild() }.shut() } }

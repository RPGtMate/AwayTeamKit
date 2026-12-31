package tricorder

/**
 * Where each sound can be loaded, the best first, then the backups: first the same recording on another site, then another one of the same show.
 * T TrekCore, D Star Trek Dimension, A Internet Archive (see Community.SITES). #from-to in seconds: only that part. ~ before a cue: borrowed from a neighbouring era, for want of its own.
 * Checked in December 2026 by the labels of the sites, by comparing the recordings with each other, and by Codex. What is not here has no authentic recording on these sites, and the app plays its own sound:
 * A red alert is a whole number of its own periods, measured in the recording, because the app repeats it without a gap.
 * no yellow alert of the later shows (they have none), no alert of Enterprise, no closing lid. The yellow alert of the original series is its red one (Alerts.kt). tools/check_sources.py asks every address before each release.
 */
const val COMMUNITY_LIST = """
open = D technology/federation/tricopen.wav, T tricorder/tng_tricorder_open.mp3
key = D computer/federation/keyok2.wav, T computer/keyok2.mp3
result = T tricorder/tng_tricorder6.mp3, T tricorder/tng_tricorder5.mp3, D computer/federation/inputok1.wav
scan = D technology/federation/tricscan1.wav, T tricorder/tng_tricorder12.mp3
deep = D technology/federation/tricscan2.wav, T tricorder/tng_tricorder10.mp3
medical = D technology/federation/medicalscan.wav

tricorder-ent/key = T viewscreen/ent_screen3.mp3
tricorder-ent/result = T viewscreen/ent_screen5.mp3
tricorder-ent/scan = T tricorder/tng_tricorder11.mp3#0.8-2.81 // T'Pol's, whatever the file is called

tricorder-tos/key = D computer/federation/keypress1.wav, T toscomputer/tos_keypress1.mp3
tricorder-tos/result = D computer/federation/keypress5.wav, T toscomputer/tos_keypress5.mp3
tricorder-tos/alert = T tricorder/tos_tricoder_alert.mp3
tricorder-tos/scan = T tricorder/tos_tricorder_scan.mp3#0.35-3.69, A MECHANISM/SCIMech_Original Star Trek Enterprise Tricorder_CS_USC.mp3#0-10
tricorder-tos/deep = A MECHANISM/SCIMech_Original Star Trek Enterprise Tricorder_CS_USC.mp3#0-10, T tricorder/tos_tricorder_scan.mp3#0.35-3.69
tricorder-tos/medical = T medicaldevices/tos_medicalscanner_handheld_1.mp3#0.45-6.11

// Strange New Worlds: its makers built the tricorder and the consoles from sounds of the old series
~tricorder-snw/key = D computer/federation/keypress1.wav, T toscomputer/tos_keypress1.mp3
~tricorder-snw/result = D computer/federation/keypress5.wav, T toscomputer/tos_keypress5.mp3
~tricorder-snw/alert = T tricorder/tos_tricoder_alert.mp3
~tricorder-snw/scan = T tricorder/tos_tricorder_scan.mp3#0.35-3.69, A MECHANISM/SCIMech_Original Star Trek Enterprise Tricorder_CS_USC.mp3#0-10
~tricorder-snw/deep = A MECHANISM/SCIMech_Original Star Trek Enterprise Tricorder_CS_USC.mp3#0-10, T tricorder/tos_tricorder_scan.mp3#0.35-3.69
~tricorder-snw/medical = T medicaldevices/tos_medicalscanner_handheld_1.mp3#0.45-6.11

ent/key = T viewscreen/ent_screen3.mp3
ent/open = T viewscreen/ent_screen01.mp3, T viewscreen/ent_screen4.mp3
ent/close = T viewscreen/ent_screen02.mp3
ent/on = T toscomputer/ent_resumelog.mp3
ent/off = T toscomputer/ent_pauselog.mp3
ent/ok = T viewscreen/ent_screen5.mp3

tos/key = D computer/federation/keypress1.wav, T toscomputer/tos_keypress1.mp3
tos/open = D technology/federation/sensordisplay.wav, T toscomputer/tos_sensordisplay_clean.mp3
tos/close = D computer/federation/keypress4.wav, T toscomputer/tos_keypress4.mp3
tos/on = D technology/federation/mainscr1.wav, T toscomputer/tos_com_beep_3.mp3
tos/off = D computer/federation/keypress6.wav, T toscomputer/tos_keypress6.mp3
tos/ok = D computer/federation/keypress5.wav, T toscomputer/tos_keypress5.mp3
tos/busy = T toscomputer/tos_computerthinking1_ep.mp3#0.1-2.6, D computer/federation/compaccess.wav, T toscomputer/sequences/tos_library.mp3
tos/alarm = T redalertandklaxons/tos_red_alert.mp3#1.95-7.678, T redalertandklaxons/tng_red_alert1.mp3#2.3-8.071, D computer/federation/alarm1.wav // the original and the next generation share it

~snw/key = D computer/federation/keypress1.wav, T toscomputer/tos_keypress1.mp3
~snw/open = D technology/federation/sensordisplay.wav, T toscomputer/tos_sensordisplay_clean.mp3
~snw/close = D computer/federation/keypress4.wav, T toscomputer/tos_keypress4.mp3
~snw/on = D technology/federation/mainscr1.wav, T toscomputer/tos_com_beep_3.mp3
~snw/off = D computer/federation/keypress6.wav, T toscomputer/tos_keypress6.mp3
~snw/ok = D computer/federation/keypress5.wav, T toscomputer/tos_keypress5.mp3
~snw/busy = T toscomputer/tos_computerthinking1_ep.mp3#0.1-2.6, D computer/federation/compaccess.wav, T toscomputer/sequences/tos_library.mp3
~snw/alarm = T redalertandklaxons/tos_red_alert.mp3#1.95-7.678, T redalertandklaxons/tng_red_alert1.mp3#2.3-8.071, D computer/federation/alarm1.wav

film/key = D computer/federation/keyok5.wav, T computer/keyok5.mp3
film/open = D computer/federation/scrdisplay2.wav
film/close = D computer/federation/scrclose2.wav
~film/on = D computer/federation/scrshow.wav, T computer/scrshow.mp3
film/off = D technology/federation/deskviewer2.wav, T computer/deskviewer2.mp3
film/ok = D computer/federation/keyok4.wav, T computer/keyok4.mp3
~film/denied = D computer/federation/inputfailed1.wav, T computer/input_failed_clean.mp3
~film/busy = D computer/federation/processing3.wav, T computer/processing3.mp3
film/alarm = D computer/federation/alarm2.wav
film/intruder = T redalertandklaxons/tng_nemesis_intruder_alert.mp3#0.05-8.642

tng/key = D computer/federation/keyok1.wav, T computer/keyok1.mp3
tng/open = D computer/federation/scrdisplay1.wav, T computer/computerbeep_16.mp3
tng/close = D computer/federation/scrclose1.wav
tng/on = D computer/federation/scrshow.wav, T computer/scrshow.mp3
tng/off = D computer/federation/scrhide.wav, T computer/computerbeep_41.mp3
tng/ok = D computer/federation/inputok1.wav, T computer/input_ok_1_clean.mp3
tng/denied = D computer/federation/inputfailed1.wav, T computer/input_failed_clean.mp3
tng/busy = D computer/federation/processing2.wav, T computer/processing2.mp3
tng/alarm = T redalertandklaxons/tng_red_alert1.mp3#2.3-8.071, D computer/federation/alarm1.wav, T redalertandklaxons/tng_red_alert3.mp3

ds9/key = D computer/cardassian/keyok.wav, T computer/ds9_ops_button_1.mp3
ds9/open = D computer/cardassian/scrdisplay2.wav
ds9/close = D computer/cardassian/scrscroll.wav, T computer/scrscroll3.mp3
ds9/on = D computer/cardassian/scrdisplay1.wav
ds9/off = D computer/cardassian/scroff.wav
ds9/ok = D computer/cardassian/inputok1.wav, T computer/input_ok_2_clean.mp3
ds9/denied = D computer/cardassian/keydenied.wav, T computer/input_failed2_clean.mp3
ds9/busy = D computer/cardassian/processing.wav, T computer/processing.mp3
ds9/alarm = T redalertandklaxons/ds9_red_alert.mp3, T redalertandklaxons/ds9_red_alert2.mp3

voy/key = D computer/federation/keyok3.wav, T computer/keyok3.mp3
voy/open = D computer/federation/scrdisplay1.wav, T computer/computerbeep_16.mp3
voy/close = D computer/federation/scrclose1.wav
~voy/on = D computer/federation/scrshow.wav, T computer/scrshow.mp3
~voy/off = D computer/federation/scrhide.wav, T computer/computerbeep_41.mp3
voy/ok = D computer/federation/inputok2.wav, T computer/input_ok_3_clean.mp3
voy/denied = D computer/federation/keydenied.wav
~voy/busy = D computer/federation/processing3.wav, T computer/processing3.mp3
voy/blue = T redalertandklaxons/voybluealert.mp3#0.487-10.412
voy/intruder = T redalertandklaxons/voy_intruder_alert.mp3#0-6.002
voy/alarm = T redalertandklaxons/voy_redalert.mp3#0.8-5.452, T redalertandklaxons/voy_redalert_2.mp3#0-5, D computer/federation/alarm2.wav
"""

package com.obsremote.phone

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale

internal val BG = Color(0xFF14181F)
internal val CARD = Color(0xFF1D232D)
internal val EDGE = Color(0xFF2C3543)
internal val TEXT = Color(0xFFE9EDF3)
internal val DIM = Color(0xFF9AA7B8)
internal val GREEN = Color(0xFF35C27A)
internal val RED = Color(0xFFD7323A)
internal val AMBER = Color(0xFFF0B441)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("obs_remote", Context.MODE_PRIVATE)
        AppLang.load(this)   // the phone's language, or the one chosen on the About page
        setContent {
            val lang = AppLang.lang
            MaterialTheme(colorScheme = darkColorScheme(primary = GREEN, background = BG, surface = CARD)) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    Column(Modifier.fillMaxSize().background(BG).safeDrawingPadding()) {
                    UpdateBar(lang, this@MainActivity)
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        // Saved OBS: connect straight away; Disconnect goes back to the first screen.
                        var target by remember {
                            mutableStateOf(prefs.getString("host", "")?.takeIf { it.isNotEmpty() && prefs.getBoolean("auto", false) }
                                ?.let { Target(prefs.getString("kind", "obs") ?: "obs", it, prefs.getInt("port", Obs.DEFAULT_PORT),
                                    prefs.getString("user", "") ?: "", prefs.getString("password", "") ?: "") })
                        }
                        var message by remember { mutableStateOf("") }
                        val t = target
                        if (t == null) {
                            ConnectScreen(lang, message, prefs) { t ->
                                prefs.edit().putString("kind", t.kind).putString("host", t.host).putInt("port", t.port)
                                    .putString("user", t.user).putString("password", t.password)
                                    .putBoolean("auto", true).apply()
                                message = ""
                                target = t
                            }
                        } else {
                            ControlScreen(t, lang) { why ->
                                prefs.edit().putBoolean("auto", false).apply()
                                message = why
                                target = null
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

// ---- words ------------------------------------------------------------------------------
private val WORDS = mapOf(
    "title" to ("Stream Control" to "Stream Control"),
    "searching" to ("Looking for OBS and vMix on this Wi-Fi..." to "جارٍ البحث عن OBS و vMix على هذه الشبكة..."),
    "found" to ("Found - tap it" to "تم العثور عليه - اضغط عليه"),
    "none_found" to ("OBS / vMix not found. Check the phone is on the same Wi-Fi as the PC and that OBS (WebSocket server on) or vMix is open (see below), or type the PC's address." to
            "لم يتم العثور على OBS أو vMix. تأكد أن الموبايل على نفس شبكة الكمبيوتر وأن OBS (مع تفعيل WebSocket) أو vMix مفتوح (انظر بالأسفل)، أو اكتب عنوان الكمبيوتر."),
    "search_again" to ("Search again" to "ابحث مرة أخرى"),
    "pc_section" to ("Open on the PC" to "افتح على الكمبيوتر"),
    "pc_open" to ("Open {app}" to "افتح {app}"),
    "pc_closed" to ("{app} is closed on {pc}." to "{app} مغلق على {pc}."),
    "pc_opening" to ("Opening {app} on {pc}... (can take up to a minute)" to "جارٍ فتح {app} على {pc}... (قد يستغرق حتى دقيقة)"),
    "pc_open_failed" to ("The PC helper on {pc} did not answer." to "أداة الكمبيوتر على {pc} لم ترد."),
    "pc_slow" to ("{app} did not answer yet. Look at the PC's screen, then press Search again." to
            "{app} لم يرد بعد. انظر إلى شاشة الكمبيوتر، ثم اضغط ابحث مرة أخرى."),
    "pc_unreached_obs" to ("OBS is open on {pc}, but the app can't reach it: in OBS turn on Tools > WebSocket Server Settings > Enable WebSocket server." to
            "OBS مفتوح على {pc}، لكن التطبيق لا يصل إليه: في OBS فعّل Tools > WebSocket Server Settings > Enable WebSocket server."),
    "pc_unreached_vmix" to ("vMix is open on {pc} and still starting, or its Web Controller is off (vMix Settings > Web Controller)." to
            "vMix مفتوح على {pc} وما زال يبدأ، أو أن Web Controller مغلق (vMix Settings > Web Controller)."),
    "address" to ("PC address" to "عنوان الكمبيوتر"),
    "password" to ("OBS WebSocket password" to "كلمة سر WebSocket في OBS"),
    "connect" to ("Connect" to "اتصال"),
    "scan" to ("Scan QR code from OBS" to "امسح رمز QR من OBS"),
    "scan_how" to ("In OBS: Tools > WebSocket Server Settings > Show Connect Info. Scan the QR code shown there." to
            "في OBS: Tools ثم WebSocket Server Settings ثم Show Connect Info. امسح رمز QR الظاهر هناك."),
    "not_obs_qr" to ("That is not OBS's QR code. Use the one in Show Connect Info." to
            "هذا ليس رمز QR الخاص بـ OBS. استخدم الرمز الموجود في Show Connect Info."),
    "or_type" to ("Or type them:" to "أو اكتبهما:"),
    "connecting" to ("Connecting..." to "جارٍ الاتصال..."),
    "wrong_password" to ("Wrong password. In OBS: Tools > WebSocket Server Settings > Show Connect Info." to
            "كلمة سر خاطئة. في OBS: Tools ثم WebSocket Server Settings ثم Show Connect Info."),
    "no_obs" to ("Could not reach OBS or vMix at this address." to "تعذر الوصول إلى OBS أو vMix على هذا العنوان."),
    "how" to ("In OBS on the PC: Tools > WebSocket Server Settings > tick Enable WebSocket server. Press Show Connect Info to see the PC's address and password." to
            "في OBS على الكمبيوتر: Tools ثم WebSocket Server Settings ثم فعّل Enable WebSocket server. اضغط Show Connect Info لترى عنوان الكمبيوتر وكلمة السر."),
    "program" to ("PROGRAM" to "البرنامج"),
    "preview" to ("PREVIEW" to "المعاينة"),
    "on_air" to ("ON AIR" to "على الهواء"),
    "live" to ("LIVE" to "مباشر"),
    "not_live" to ("Not streaming" to "لا يوجد بث"),
    "take" to ("TAKE  ⇄" to "إرسال للبث  ⇄"),
    "no_picture" to ("No picture" to "لا توجد صورة"),
    "hint" to ("Tap a scene to put it in Preview, then TAKE. Hold a scene to switch straight to it. Tap a big picture to enlarge it." to
            "اضغط على مشهد لوضعه في المعاينة ثم اضغط إرسال للبث. اضغط مطولًا على مشهد للتحويل إليه مباشرة. اضغط على صورة كبيرة لتكبيرها."),
    "hint_vmix" to ("Tap an input to put it in Preview, then TAKE. Hold an input to cut straight to it. 1 2 3 4 under an input put it on that overlay or take it off. Audio = its sound on or off, M = its sound goes to the stream." to
            "اضغط على مدخل لوضعه في المعاينة ثم اضغط إرسال للبث. اضغط مطولًا على مدخل للتحويل إليه مباشرة. الأزرار 1 2 3 4 تحت المدخل تضعه على تلك الطبقة (Overlay) أو تزيله. زر الصوت يفتح صوته أو يغلقه، و M يرسل صوته إلى البث."),
    "lost" to ("Connection lost - trying again..." to "انقطع الاتصال - جارٍ المحاولة..."),
    "disconnect" to ("Disconnect" to "قطع الاتصال"),
    "both" to ("Both" to "الاثنين"),
    "studio_on" to ("Studio mode: ON" to "وضع الاستوديو: يعمل"),
    "studio_off" to ("Studio mode: OFF" to "وضع الاستوديو: مغلق"),
    "tab_switch" to ("Switcher" to "المشاهد"),
    "tab_audio" to ("Audio" to "الصوت"),
    "tab_stream" to ("Stream" to "البث"),
    "tab_screens" to ("Screens" to "الشاشات"),
    "upd_check" to ("Check for updates" to "ابحث عن تحديث"),
    "upd_checking" to ("Checking..." to "جارٍ البحث..."),
    "upd_latest" to ("You have the latest version." to "لديك أحدث إصدار."),
    "upd_check_failed" to ("Could not check for updates. Is the phone on the internet?" to "تعذر البحث عن تحديث. هل الموبايل متصل بالإنترنت؟"),
    "upd_available" to ("Update available: version {v}" to "يوجد تحديث: الإصدار {v}"),
    "upd_downloading" to ("Downloading... {p}%" to "جارٍ التنزيل... {p}%"),
    "upd_permission" to ("Allow \"Install unknown apps\" for Stream Control, come back, then tap Update again." to
            "اسمح بـ \"تثبيت التطبيقات غير المعروفة\" لتطبيق Stream Control، ثم ارجع واضغط تحديث مرة أخرى."),
    "upd_failed" to ("Download failed. Check the internet and try again." to "فشل التنزيل. تأكد من الإنترنت وحاول مرة أخرى."),
    "upd_now" to ("Update" to "تحديث"),
    "screens_title" to ("Program on a screen" to "البرنامج على شاشة"),
    "screens_note" to ("Shows the Program (what is live) full screen on a display connected to the PC, or in its own window. Like OBS's Fullscreen Projector." to
            "يعرض البرنامج (ما هو على الهواء) بملء الشاشة على شاشة متصلة بالكمبيوتر، أو في نافذة منفصلة. مثل Fullscreen Projector في OBS."),
    "show_here" to ("Show Program" to "اعرض البرنامج"),
    "main_screen" to ("Main screen - this covers OBS on the PC" to "الشاشة الرئيسية - ستغطي OBS على الكمبيوتر"),
    "main_screen_vmix" to ("Main screen - this covers vMix on the PC" to "الشاشة الرئيسية - ستغطي vMix على الكمبيوتر"),
    "window" to ("Separate window" to "نافذة منفصلة"),
    "window_note" to ("A window on the PC you can move and resize" to "نافذة على الكمبيوتر يمكن تحريكها وتغيير حجمها"),
    "open_window" to ("Open window" to "افتح نافذة"),
    "opened" to ("Opened: {x}" to "تم الفتح: {x}"),
    "open_failed" to ("OBS could not open it: {x}" to "تعذر على OBS فتحها: {x}"),
    "close_note" to ("On the PC you can also close a projector with Esc, or right-click it and choose Close." to
            "على الكمبيوتر يمكنك أيضاً إغلاق العرض بزر Esc، أو بالزر الأيمن واختيار Close."),
    "hide_all" to ("Hide projectors" to "أخفِ العرض"),
    "hidden" to ("Projectors closed" to "تم إغلاق العرض"),
    "hide_failed" to ("Could not hide: {x}" to "تعذر الإخفاء: {x}"),
    "need_helper" to ("To hide projectors from the phone, install the PC helper once on the OBS computer. Download OBS-Remote-PC-Helper.zip from {x} , unzip it and run \"Install OBS Remote helper\"." to
            "لإخفاء العرض من الموبايل، ثبّت أداة الكمبيوتر مرة واحدة على جهاز OBS. نزّل OBS-Remote-PC-Helper.zip من {x} ، فك الضغط وشغّل \"Install OBS Remote helper\"."),
    "soft" to ("Will look soft: OBS draws at {c}. Fix: OBS Settings > Video > Base (Canvas) 1920x1080." to
            "ستبدو غير واضحة: OBS يرسم بدقة {c}. الحل: OBS Settings > Video > Base (Canvas) على 1920x1080."),
    "refresh" to ("Refresh" to "تحديث"),
    "no_screens" to ("No displays reported by OBS." to "لم يُبلغ OBS عن أي شاشات."),
    "reconnecting" to ("Reconnecting..." to "جارٍ إعادة الاتصال..."),
    "audio_title" to ("Audio mixer" to "خلاط الصوت"),
    "audio_note" to ("Live sound levels. Talk or play something: the bars should move." to
            "مستوى الصوت مباشرة. تكلم أو شغّل صوتًا: يجب أن تتحرك الأشرطة."),
    "audio_none" to ("No sound sources are active." to "لا توجد مصادر صوت نشطة."),
    "muted" to ("MUTED" to "مكتوم"),
    "vm_audio" to ("Audio" to "الصوت"),
    "vm_no_audio" to ("no audio" to "بلا صوت"),
    "vm_audio_on" to ("Audio is ON" to "الصوت يعمل"),
    "vm_audio_off" to ("Audio is OFF" to "الصوت مغلق"),
    "vm_master_on" to ("M: goes to the stream" to "M: يصل إلى البث"),
    "vm_master_off" to ("M: not in the stream" to "M: لا يصل إلى البث"),
    "vm_off_title" to ("Turn off the sound of {x}?" to "إيقاف صوت {x}؟"),
    "vm_off_note" to ("You are live: viewers will stop hearing it at once." to "أنت على الهواء: سيتوقف المشاهدون عن سماعه فوراً."),
    "vm_off_yes" to ("Turn off" to "إيقاف"),
    "mw_muted" to ("Master is muted in vMix: the stream has no sound." to "Master مكتوم في vMix: البث بلا صوت."),
    "mw_volume" to ("Master volume is at zero in vMix: the stream has no sound." to "مستوى Master صفر في vMix: البث بلا صوت."),
    "mw_inputs" to ("No sound in Master: no input has both Audio and M on." to "لا يوجد صوت في Master: لا يوجد مدخل صوته مفتوح ومعه M."),
    "mw_silent" to ("No sound in Master for 10 seconds or more. Check the microphone or the camera's Line in cable." to
            "لا يوجد صوت في Master منذ 10 ثوانٍ أو أكثر. تأكد من الميكروفون أو كابل Line in في الكاميرا."),
    "mw_turn_on" to ("Turn on" to "تشغيل"),
    "mw_open" to ("Open Audio" to "افتح الصوت"),
    "listen" to ("Listen on the phone" to "استمع من الموبايل"),
    "listen_stop" to ("Stop listening" to "أوقف الاستماع"),
    "listen_starting" to ("Connecting to the sound..." to "جارٍ الاتصال بالصوت..."),
    "listen_note_vmix" to ("Hear what vMix plays on the PC, in full quality. Use headphones near the microphones, or it will whistle." to
            "اسمع ما يشغّله vMix على الكمبيوتر بجودة كاملة. استخدم سماعة رأس قرب الميكروفونات حتى لا يحدث صفير."),
    "listen_note_obs" to ("Hear the sound OBS sends to the stream, in full quality (no monitoring needed). Use headphones near the microphones, or it will whistle." to
            "اسمع الصوت الذي يرسله OBS إلى البث بجودة كاملة (بدون Monitoring). استخدم سماعة رأس قرب الميكروفونات حتى لا يحدث صفير."),
    "lv_" to ("Checking the sound..." to "جارٍ فحص الصوت..."),
    "lv_good" to ("Sound is working, level is good" to "الصوت يعمل والمستوى جيد"),
    "lv_none" to ("No sound" to "لا يوجد صوت"),
    "lv_quiet" to ("Too quiet: turn it up" to "الصوت منخفض جداً: ارفعه"),
    "lv_loud" to ("Too loud: the sound is distorted, turn it down" to "الصوت عالٍ جداً ومشوّه: اخفضه"),
    "lv_left" to ("Only the left side has sound" to "الصوت في الجهة اليسرى فقط"),
    "lv_right" to ("Only the right side has sound" to "الصوت في الجهة اليمنى فقط"),
    "lv_vmix_quiet_pc" to ("Master has sound, but vMix is not playing it on the PC. In vMix: Settings > Audio Outputs, choose a device for Master." to
            "يوجد صوت في Master لكن vMix لا يشغّله على الكمبيوتر. في vMix: ‏Settings > Audio Outputs واختر جهازاً لـ Master."),
    "listen_err_helper" to ("The PC helper did not answer. Start it on the PC." to "أداة الكمبيوتر لم ترد. شغّلها على الكمبيوتر."),
    "listen_err_old" to ("The PC helper is too old for listening (version 9 needed). Download the new one from {x}" to
            "أداة الكمبيوتر قديمة ولا تدعم الاستماع (مطلوب الإصدار 9). نزّل الجديدة من {x}"),
    "listen_err_vmix" to ("vMix is not open on that PC." to "vMix ليس مفتوحاً على هذا الكمبيوتر."),
    "listen_err_busy" to ("Another phone is listening now." to "موبايل آخر يستمع الآن."),
    "listen_err_device" to ("The PC could not capture the sound. Is a sound device connected?" to "تعذّر التقاط الصوت من الكمبيوتر. هل يوجد جهاز صوت متصل؟"),
    "listen_err_script" to ("On the OBS PC, run \"Install OBS Remote helper\" once (in OBS-Remote-PC-Helper.zip from {x})." to
            "على كمبيوتر OBS شغّل \"Install OBS Remote helper\" مرة واحدة (داخل OBS-Remote-PC-Helper.zip من {x})."),
    "listen_err_script_old" to ("Close OBS and open it once, so it loads the new listening script. The newest PC helper must have run first." to
            "أغلق OBS وافتحه مرة واحدة ليحمّل سكربت الاستماع الجديد. يجب أن تكون أحدث أداة كمبيوتر قد عملت أولاً."),
    "listen_err_lost" to ("The sound stopped. Press Listen to try again." to "توقف الصوت. اضغط استماع للمحاولة مرة أخرى."),
    "silent" to ("No sound" to "لا يوجد صوت"),
    "bitrate" to ("Bitrate" to "معدل البث"),
    "dropped" to ("Dropped frames" to "إطارات مفقودة"),
    "start_stream" to ("Start stream" to "ابدأ البث"),
    "end_stream" to ("End stream" to "أنهِ البث"),
    "please_wait" to ("Please wait..." to "انتظر..."),
    "stream_note_vmix" to ("Uses the stream settings saved in vMix (Stream settings, destination 1)." to
            "يستخدم إعدادات البث المحفوظة في vMix (إعدادات البث، الوجهة 1)."),
    "stream_note" to ("Uses the stream settings saved in OBS (Settings > Stream)." to
            "يستخدم إعدادات البث المحفوظة في OBS (Settings ثم Stream)."),
    "sure_start" to ("Start the stream?" to "هل تريد بدء البث؟"),
    "sure_start_note" to ("OBS will go live now with the stream settings saved on the PC." to
            "سيبدأ OBS البث الآن بإعدادات البث المحفوظة على الكمبيوتر."),
    "sure_end" to ("End the stream?" to "هل تريد إنهاء البث؟"),
    "sure_end_note" to ("Viewers will stop seeing the live video." to "سيتوقف المشاهدون عن رؤية البث المباشر."),
    "yes_start" to ("Yes, start" to "نعم، ابدأ"),
    "yes_end" to ("Yes, end it" to "نعم، أنهِ"),
    "cancel" to ("Cancel" to "إلغاء"),
    "tab_help" to ("Help" to "المساعدة"),
    "works_with" to ("For OBS and vMix" to "لـ OBS و vMix"),
    "hide_vmix" to ("Hide (Fullscreen off)" to "أخفِ (إيقاف الشاشة الكاملة)"),
    "vmix_user" to ("vMix username (only if set in vMix)" to "اسم مستخدم vMix (فقط لو تم ضبطه في vMix)"),
    "helper_updated" to ("The PC helper is updating itself to version {v}." to "أداة الكمبيوتر تحدّث نفسها إلى الإصدار {v}."),
    "vmix_password" to ("vMix password (only if set in vMix)" to "كلمة سر vMix (فقط لو تم ضبطها في vMix)"),
    "how_vmix" to ("vMix: works by itself (vMix Settings > Web Controller must be on, it is by default). For live pictures run the vMix picture helper on the vMix PC: see How to use." to
            "vMix: يعمل مباشرة (يجب أن يكون vMix Settings > Web Controller مفعّلاً، وهو مفعّل افتراضياً). للصور المباشرة شغّل أداة صور vMix على جهاز vMix: انظر طريقة الاستخدام."),
    "vmix_fullscreen" to ("vMix Fullscreen output" to "شاشة vMix الكاملة (Fullscreen)"),
    "vmix_fullscreen_note" to ("Shows on the screen chosen in vMix Settings > Outputs/NDI/SRT > Fullscreen." to
            "يظهر على الشاشة المختارة في vMix Settings > Outputs/NDI/SRT > Fullscreen."),
    "screen_n" to ("Screen {n}" to "الشاشة {n}"),
    "stream_key" to ("Stream key" to "مفتاح البث"),
    "stream_service" to ("Service in OBS: {x}" to "الخدمة في OBS: {x}"),
    "stream_server" to ("Server (RTMP address)" to "السيرفر (عنوان RTMP)"),
    "stream_key_field" to ("Stream key" to "مفتاح البث"),
    "show_key" to ("Show" to "إظهار"),
    "hide_key" to ("Hide" to "إخفاء"),
    "stream_key_note" to ("Changes OBS's stream settings. Leave the server as it is to keep the service chosen in OBS (YouTube, Facebook...); a new server address makes it a Custom server." to
            "يغيّر إعدادات البث في OBS. اترك السيرفر كما هو للإبقاء على الخدمة المختارة في OBS (يوتيوب، فيسبوك...)؛ عنوان سيرفر جديد يجعلها سيرفر مخصص (Custom)."),
    "stream_key_note_vmix" to ("Sets vMix's first stream destination. Leave the server empty to keep the one set in vMix." to
            "يضبط أول وجهة بث في vMix. اترك السيرفر فارغاً للإبقاء على المضبوط في vMix."),
    "stream_key_live" to ("You are live: the new key is used the next time the stream starts." to
            "أنت على الهواء: المفتاح الجديد يُستخدم في المرة القادمة التي يبدأ فيها البث."),
    "stream_key_saved" to ("Saved in {x}." to "تم الحفظ في {x}."),
    "stream_key_failed" to ("Could not save: {x}" to "تعذّر الحفظ: {x}"),
    "save" to ("Save" to "حفظ"),
    "close" to ("Close" to "إغلاق"),
    "vmix_on_top" to ("vMix Fullscreen here: whole screen, always on top." to "شاشة vMix الكاملة هنا: كامل الشاشة وفوق كل النوافذ."),
    "vmix_choose_tip" to ("To choose the screen and keep it on top, run the newest vMix picture helper on the vMix PC (How to use > vMix), then Refresh." to
            "لاختيار الشاشة وإبقائها فوق كل النوافذ، شغّل أحدث أداة صور vMix على كمبيوتر vMix (طريقة الاستخدام > vMix)، ثم تحديث."),
    "screens_note_vmix" to ("Turns vMix's Fullscreen output on or off, showing the Program on the PC's other screen (for example the TV)." to
            "يشغّل أو يوقف شاشة vMix الكاملة، لعرض البرنامج على الشاشة الأخرى للكمبيوتر (مثل التلفزيون)."),
    "no_picture_vmix" to ("No picture: start the vMix picture helper on the PC (How to use > Using vMix). Already running? Use the newest helper and press Yes when Windows asks about the firewall." to "لا توجد صورة: شغّل أداة صور vMix على الكمبيوتر (طريقة الاستخدام > استخدام vMix). شغالة بالفعل؟ استخدم أحدث أداة واضغط Yes عندما يسأل ويندوز عن الجدار الناري."),
    "tab_about" to ("About" to "حول"),
    "open_help" to ("How to use" to "طريقة الاستخدام"),
    "open_about" to ("About / Language" to "حول / اللغة"),
)

private fun w(key: String, lang: String): String {
    val p = WORDS[key] ?: return key
    return if (lang == "ar") p.second else p.first
}

// ---- connect --------------------------------------------------------------------------
@Composable
private fun ConnectScreen(lang: String, message: String, prefs: SharedPreferences,
                          onConnected: (Target) -> Unit) {
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<Found>?>(null) }
    var kind by remember { mutableStateOf(prefs.getString("kind", "obs") ?: "obs") }
    var address by remember {
        val h = prefs.getString("host", "") ?: ""
        val p = prefs.getInt("port", Obs.DEFAULT_PORT)
        mutableStateOf(if (h.isEmpty()) "" else if (p == Mixers.defaultPort(kind)) h else "$h:$p")
    }
    var user by remember { mutableStateOf(prefs.getString("user", "") ?: "") }
    var password by remember { mutableStateOf(prefs.getString("password", "") ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(if (message == "password") w("wrong_password", lang) else "") }
    var round by remember { mutableIntStateOf(0) }
    // PCs running the Stream Control PC helper: they can open OBS / vMix when asked
    var pcs by remember { mutableStateOf<List<PcHelper.Pc>>(emptyList()) }
    var opening by remember { mutableStateOf("") }     // message while OBS / vMix is being opened

    LaunchedEffect(round) {
        found = null
        val list = kotlinx.coroutines.coroutineScope {
            val helpers = async { PcHelper.search(prefs.getString("host", "") ?: "") }
            val mixers = searchAll()
            pcs = helpers.await()
            mixers
        }
        // keep the PC helpers up to date (they fetch the newest one from GitHub themselves)
        for (pc in pcs) scope.launch { PcHelper.keepUpdated(pc.host) }
        found = list
        if (list.size == 1 && address.isEmpty()) { address = list[0].host; kind = list[0].kind }
    }

    var scanned by remember { mutableStateOf<String?>(null) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { scanned = it }          // null: the person pressed Back
    }

    fun connect() {
        val typed = address.trim()
        val hp = Obs.split(typed) ?: return
        busy = true
        error = ""
        scope.launch {
            // which program: the one tapped in the list, else by port (8088 = vMix), else try OBS then vMix
            val hasPort = typed.substringAfterLast(']').contains(':')
            val k = when {
                hasPort -> if (hp.second == Vmix.DEFAULT_PORT) "vmix" else "obs"
                found?.any { it.host == hp.first && it.kind == kind } == true -> kind
                Vmix.isVmix(hp.first) && !portOpen(hp.first, Obs.DEFAULT_PORT) -> "vmix"
                else -> "obs"
            }
            var port = if (hasPort) hp.second else Mixers.defaultPort(k)
            suspend fun attempt(): String? {
                val m = Mixers.create(k, hp.first, port, user, password)
                return try {
                    m.connect()
                    m.scenes()
                    null
                } catch (e: WrongPassword) {
                    "wrong_password"
                } catch (e: Exception) {
                    "no_obs"
                } finally {
                    m.close()
                }
            }
            var result = attempt()
            // OBS wants a password: the Stream Control PC helper on that PC can read it from OBS's settings
            if (result == "wrong_password" && k == "obs") {
                PcHelper.obs(hp.first)?.let { got ->
                    if (got.second != password || got.first != port) {
                        password = got.second
                        port = got.first
                        result = attempt()
                    }
                }
            }
            busy = false
            kind = k
            if (result == null) onConnected(Target(k, hp.first, port, user, password)) else error = w(result, lang)
        }
    }

    /** Ask the PC to open OBS / vMix, wait until it answers, then connect to it. */
    fun openOnPc(pc: PcHelper.Pc, k: String) {
        val app = if (k == "vmix") "vMix" else "OBS"
        error = ""
        opening = w("pc_opening", lang).replace("{app}", app).replace("{pc}", pc.name)
        scope.launch {
            if (!PcHelper.open(pc.host, k)) {
                opening = ""
                error = w("pc_open_failed", lang).replace("{pc}", pc.name)
                return@launch
            }
            var up = false
            for (i in 0 until 45) {          // up to about 90 seconds: vMix takes a while to start
                kotlinx.coroutines.delay(2000)
                up = if (k == "vmix") Vmix.isVmix(pc.host) else portOpen(pc.host, Obs.DEFAULT_PORT)
                if (up) break
            }
            opening = ""
            if (!up) {
                error = w("pc_slow", lang).replace("{app}", app)
                round++
                return@launch
            }
            if (k == "vmix") kotlinx.coroutines.delay(1500)     // let vMix finish loading its inputs
            // use what was saved for this program, if anything
            if (prefs.getString("kind", "") == k) {
                user = prefs.getString("user", "") ?: ""
                password = prefs.getString("password", "") ?: ""
            } else if (kind != k) { user = ""; password = "" }
            address = pc.host
            kind = k
            found = (found ?: emptyList()) + Found(k, pc.host, Mixers.defaultPort(k))
            connect()
        }
    }

    LaunchedEffect(scanned) {
        val code = scanned ?: return@LaunchedEffect
        scanned = null
        val got = Obs.fromQr(code)
        if (got == null) {
            error = w("not_obs_qr", lang)
        } else {
            address = got.first
            password = got.second
            connect()
        }
    }

    var page by remember { mutableStateOf<String?>(null) }
    val shown = page
    if (shown != null) {
        BackHandler { page = null }   // the phone's Back button returns here instead of closing the app
        val activity = LocalContext.current as ComponentActivity
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageWithBack(lang, onBack = { page = null }) {
                if (shown == "help") HelpPage(lang, kind) else AboutPage(lang, activity)
            }
        }
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text(w("title", lang), color = TEXT, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(w("works_with", lang), color = DIM, fontSize = 14.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { page = "help" }, border = BorderStroke(1.dp, EDGE)) {
                Text("?  " + w("open_help", lang), color = TEXT)
            }
            OutlinedButton(onClick = { page = "about" }, border = BorderStroke(1.dp, EDGE)) {
                Text("ⓘ  " + w("open_about", lang), color = TEXT)
            }
        }
        Button(
            onClick = {
                error = ""
                scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt(w("scan_how", lang)).setBeepEnabled(false).setOrientationLocked(false))
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(64.dp)
        ) {
            Text("▦  " + w("scan", lang), fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        Text(w("scan_how", lang), color = DIM, fontSize = 13.sp)
        val list = found
        when {
            list == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(w("searching", lang), color = DIM)
            }
            list.isEmpty() -> Text(w("none_found", lang), color = AMBER)
            else -> {
                Text(w("found", lang), color = DIM)
                list.forEach { f ->
                    val chosen = f.host == address && f.kind == kind
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(if (chosen) Color(0xFF1D3A2B) else CARD)
                            .border(1.dp, if (chosen) GREEN else EDGE, RoundedCornerShape(10.dp))
                            .clickable {
                                if (f.kind != kind) { password = ""; user = "" }
                                address = f.host; kind = f.kind
                            }.padding(14.dp)
                    ) {
                        Text((if (f.kind == "vmix") "vMix" else "OBS") + "  •  ${f.host}", color = TEXT,
                            fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    }
                }
            }
        }
        if (list != null) TextButton(onClick = { round++ }, enabled = opening.isEmpty()) { Text(w("search_again", lang)) }
        // ---- open OBS / vMix on a PC that runs the Stream Control PC helper ----
        if (list != null) {
            val shown = pcs.mapNotNull { pc ->
                val closed = pc.installed.filter { it !in pc.open }
                // open, but not found on the Wi-Fi: say why (another address of the same PC counts as found)
                val unreached = pc.open.filter { k -> list.none { it.kind == k } }
                if (closed.isEmpty() && unreached.isEmpty()) null else Triple(pc, closed, unreached)
            }
            if (shown.isNotEmpty() || opening.isNotEmpty()) Text(w("pc_section", lang), color = DIM)
            shown.forEach { (pc, closed, unreached) ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD)
                        .border(1.dp, EDGE, RoundedCornerShape(10.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("💻  ${pc.name}  •  ${pc.host}", color = TEXT, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    if (closed.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        closed.sorted().forEach { k ->
                            Button(onClick = { openOnPc(pc, k) }, enabled = opening.isEmpty() && !busy,
                                modifier = Modifier.weight(1f).height(50.dp)) {
                                Text("▶  " + w("pc_open", lang).replace("{app}", if (k == "vmix") "vMix" else "OBS"),
                                    fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    unreached.sorted().forEach { k ->
                        Text(w(if (k == "vmix") "pc_unreached_vmix" else "pc_unreached_obs", lang).replace("{pc}", pc.name),
                            color = AMBER, fontSize = 13.sp)
                    }
                }
            }
            if (opening.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(opening, color = TEXT)
            }
        }
        OutlinedTextField(
            value = address, onValueChange = { typed ->
                address = typed
                // show the right fields for what is typed: a port says which program, else the one found there
                val hp = Obs.split(typed)
                if (hp != null) {
                    if (typed.substringAfterLast(']').contains(':')) kind = if (hp.second == Vmix.DEFAULT_PORT) "vmix" else "obs"
                    else found?.filter { it.host == hp.first }?.map { it.kind }?.distinct()?.singleOrNull()?.let { kind = it }
                }
            }, singleLine = true,
            label = { Text(w("address", lang)) }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        if (kind == "vmix") OutlinedTextField(
            value = user, onValueChange = { user = it }, singleLine = true,
            label = { Text(w("vmix_user", lang)) }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it }, singleLine = true,
            label = { Text(w(if (kind == "vmix") "vmix_password" else "password", lang)) }, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        if (error.isNotEmpty()) Text(error, color = RED)
        Button(
            onClick = { connect() }, enabled = !busy && address.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text(w(if (busy) "connecting" else "connect", lang), fontSize = 18.sp)
        }
        Text(w("how", lang), color = DIM, fontSize = 13.sp)
        Text(w("how_vmix", lang), color = DIM, fontSize = 13.sp)
        val ctx = LocalContext.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Stream Control " + Updater.installedName(ctx), color = DIM, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { scope.launch { UpdateUi.check(ctx, manual = true) } },
                enabled = UpdateUi.status != "checking" && UpdateUi.status != "downloading") {
                Text(w(if (UpdateUi.status == "checking") "upd_checking" else "upd_check", lang))
            }
        }
        if (UpdateUi.status == "latest") Text(w("upd_latest", lang), color = GREEN, fontSize = 13.sp)
        if (UpdateUi.status == "check_failed") Text(w("upd_check_failed", lang), color = AMBER, fontSize = 13.sp)
    }
}

// ---- updates -------------------------------------------------------------------------------
object UpdateUi {
    // idle, checking, latest, check_failed, available, downloading, permission, failed
    var status by mutableStateOf("idle")
    var release by mutableStateOf<Updater.Release?>(null)
    var progress by mutableStateOf(0f)
    private var checkedOnce = false

    suspend fun check(ctx: android.content.Context, manual: Boolean) {
        if (!manual && checkedOnce) return
        checkedOnce = true
        status = "checking"
        status = try {
            val r = Updater.check(ctx)
            release = r
            if (r != null) "available" else if (manual) "latest" else "idle"
        } catch (_: Exception) {
            if (manual) "check_failed" else "idle"
        }
    }

    suspend fun update(activity: ComponentActivity) {
        if (!Updater.mayInstall(activity)) {
            status = "permission"           // Android's setting is open; come back and tap again
            return
        }
        status = "downloading"
        progress = 0f
        try {
            val file = Updater.download(activity) { progress = it }
            status = "available"
            Updater.install(activity, file)
        } catch (_: Exception) {
            status = "failed"
        }
    }
}

@Composable
private fun UpdateBar(lang: String, activity: ComponentActivity) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { UpdateUi.check(activity, manual = false) }
    val st = UpdateUi.status
    val rel = UpdateUi.release ?: return
    if (st !in listOf("available", "downloading", "permission", "failed")) return
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF1D3A2B)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(w("upd_available", lang).replace("{v}", rel.name), color = TEXT, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            val note = when (st) {
                "downloading" -> w("upd_downloading", lang).replace("{p}", "${(UpdateUi.progress * 100).toInt()}")
                "permission" -> w("upd_permission", lang)
                "failed" -> w("upd_failed", lang)
                else -> if (lang == "ar") rel.notesAr else rel.notes
            }
            if (note.isNotEmpty()) Text(note, color = if (st == "failed") AMBER else DIM, fontSize = 12.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = { scope.launch { UpdateUi.update(activity) } }, enabled = st != "downloading",
            contentPadding = PaddingValues(horizontal = 14.dp)) {
            Text(w("upd_now", lang), fontWeight = FontWeight.Bold)
        }
    }
}

// ---- control ----------------------------------------------------------------------------
@Composable
private fun ControlScreen(target: Target, lang: String, onLeave: (String) -> Unit) {
    var obs by remember { mutableStateOf<Mixer?>(null) }
    var scenes by remember { mutableStateOf(SceneList()) }
    var localPreview by remember { mutableStateOf<String?>(null) }   // used when studio mode is off
    var stream by remember { mutableStateOf(StreamInfo()) }
    var lost by remember { mutableStateOf(false) }
    val images = remember { mutableStateMapOf<String, Bitmap>() }
    var big by remember { mutableStateOf("both") }
    var tab by remember { mutableStateOf("switch") }
    // the phone's Back button goes back to the Switcher tab from any other tab
    BackHandler(enabled = tab != "switch") { tab = "switch" }
    var meters by remember { mutableStateOf<List<Pair<String, Double>>>(emptyList()) }
    val audio = remember { mutableStateMapOf<String, Pair<Boolean, Double>>() }   // muted, fader dB
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val ctx = LocalContext.current
    val listener = remember { Listener(scope, ctx) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { if (listener.on) listener.stop() }
    var masterProblem by remember { mutableStateOf<String?>(null) }      // vMix: no sound in Master
    var turnOff by remember { mutableStateOf<Pair<String, Boolean>?>(null) }   // input, true = its M button
    LaunchedEffect(Unit) {
        PcHelper.keepUpdated(target.host)?.let { v ->
            android.widget.Toast.makeText(ctx, w("helper_updated", lang).replace("{v}", v), android.widget.Toast.LENGTH_LONG).show()
        }
    }
    var livePassword by remember { mutableStateOf(target.password) }
    var livePort by remember { mutableStateOf(target.port) }
    // keep connected; read the scenes several times a second, the stream once a second
    LaunchedEffect(Unit) {
        while (isActive) {
            val o = Mixers.create(target.kind, target.host, livePort, target.user, livePassword)
            o.onMeters = { list ->
                val old = meters.toMap()
                // fall back slowly like OBS's meters, so short sounds stay visible
                meters = list.map { (n, db) -> n to maxOf(db, (old[n] ?: -100.0) - 1.5) }
            }
            try {
                o.connect()
                obs = o
                lost = false
                var n = 0
                while (isActive && o.alive) {
                    scenes = o.scenes()
                    masterProblem = o.masterProblem()
                    if (n++ % 3 == 0) stream = o.stream()
                    delay(350)
                }
            } catch (e: WrongPassword) {
                o.close()
                // OBS's password was changed? the PC helper on that PC knows the new one
                val got = if (target.kind == "obs") PcHelper.obs(target.host) else null
                if (got != null && (got.second != livePassword || got.first != livePort)) {
                    livePassword = got.second
                    livePort = got.first
                    ctx.getSharedPreferences("obs_remote", Context.MODE_PRIVATE).edit()
                        .putString("password", got.second).putInt("port", got.first).apply()
                    continue
                }
                onLeave("password")
                return@LaunchedEffect
            } catch (e: Exception) {
                // fall through: try again
            }
            obs = null
            masterProblem = null
            o.close()
            lost = true
            delay(2000)
        }
    }
    DisposableEffectClose { listener.stop(); obs?.close() }

    // connection lost because OBS / vMix was closed? The PC helper (if it runs there) can open it again
    var pcClosed by remember { mutableStateOf<PcHelper.Pc?>(null) }
    var openedAt by remember { mutableStateOf(0L) }     // when Open was pressed; 0 = not pressed
    LaunchedEffect(lost) {
        pcClosed = null
        if (!lost) { openedAt = 0L; return@LaunchedEffect }
        while (isActive) {
            val pc = PcHelper.pc(target.host)
            pcClosed = pc?.takeIf { target.kind in it.installed && target.kind !in it.open }
            if (openedAt > 0 && System.currentTimeMillis() - openedAt > 90_000) openedAt = 0L
            delay(3000)
        }
    }

    val program = scenes.program
    val preview = if (scenes.studio) scenes.preview else
        localPreview?.takeIf { it in scenes.names && it != program }
            ?: scenes.names.getOrNull((scenes.names.indexOf(program) + 1) % maxOf(1, scenes.names.size))
                ?.takeIf { it != program }
    // the picture loops run for a long time: they must always see the current values
    val nowProgram by rememberUpdatedState(program)
    val nowPreview by rememberUpdatedState(preview)
    val nowTab by rememberUpdatedState(tab)
    val nowBig by rememberUpdatedState(big)

    // pictures: program and preview each in their own loop, as fast as OBS answers;
    // the small scene pictures one at a time, slowly
    LaunchedEffect(Unit) {
        suspend fun keepFetching(which: () -> String?, width: Int, pause: Long) {
            while (isActive) {
                val o = obs
                val scene = which()
                if (o == null || !o.alive || nowTab != "switch" || scene == null) {
                    delay(200)
                    continue
                }
                try {
                    val img = o.screenshot(scene, width, 60)
                    // no picture (e.g. vMix without its picture helper): wait, never spin
                    if (img != null) images[scene] = img else delay(1000)
                } catch (_: Exception) {
                    delay(300)
                }
                if (pause > 0) delay(pause)
            }
        }
        launch { keepFetching({ nowProgram.takeIf { nowBig != "preview" } }, 640, 0) }
        launch { keepFetching({ nowPreview.takeIf { it != nowProgram && nowBig != "program" } }, 640, 0) }
        var turn = 0
        launch {
            keepFetching({
                val others = scenes.names.filter { it != nowProgram && it != nowPreview }
                if (others.isEmpty()) null else others[turn++ % others.size]
            }, 320, 400)
        }
        while (isActive) {
            delay(5000)
            images.keys.retainAll(scenes.names.toSet())
        }
    }

    // sound meters only while the Audio tab is open; mute state and fader every second or so
    LaunchedEffect(tab, obs) {
        val o = obs ?: return@LaunchedEffect
        o.subscribe(tab == "audio")
        if (tab != "audio") {
            meters = emptyList()
            return@LaunchedEffect
        }
        while (isActive && o.alive) {
            for ((name, _) in meters) {
                try { audio[name] = o.audioState(name) } catch (_: Exception) {}
            }
            delay(1200)
        }
    }

    fun act(block: suspend Mixer.() -> Unit) {
        val o = obs ?: return
        scope.launch {
            try {
                o.block()
                scenes = o.scenes()
                stream = o.stream()
            } catch (_: Exception) {
            }
        }
    }

    // vMix's Audio and M buttons. Turning one off while live asks first.
    fun sound(scene: String, master: Boolean, on: Boolean) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (!on && stream.active) turnOff = scene to master
        else act { if (master) setInputMaster(scene, on) else setInputAudio(scene, on) }
    }
    turnOff?.let { (scene, master) ->
        AlertDialog(
            onDismissRequest = { turnOff = null },
            title = { Text(w("vm_off_title", lang).replace("{x}", scene), fontWeight = FontWeight.Bold) },
            text = { Text(w("vm_off_note", lang)) },
            confirmButton = {
                Button(onClick = { turnOff = null; act { if (master) setInputMaster(scene, false) else setInputAudio(scene, false) } },
                    colors = ButtonDefaults.buttonColors(containerColor = RED, contentColor = Color.White)) {
                    Text(w("vm_off_yes", lang), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { turnOff = null }) { Text(w("cancel", lang)) } },
            containerColor = CARD, titleContentColor = TEXT, textContentColor = DIM
        )
    }

    fun choose(scene: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (scenes.studio) act { setPreview(scene) } else localPreview = scene
    }

    fun cut(scene: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!scenes.studio && scene == preview) localPreview = program
        act { setProgram(scene) }
    }

    fun take() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (scenes.studio) {
            act { transition() }
        } else {
            val target = preview ?: return
            localPreview = program
            act { setProgram(target) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // top bar
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val (text, color) = when {
                    lost || obs == null -> w("lost", lang) to AMBER
                    stream.reconnecting -> w("reconnecting", lang) to AMBER
                    stream.active -> ("● " + w("live", lang) + "  " + stream.timecode.substringBefore('.')) to RED
                    else -> w("not_live", lang) to DIM
                }
                Text(text, color = color, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (tab == "switch") for (key in listOf("both", "preview", "program")) {
                    val on = big == key
                    Text(
                        w(key, lang).lowercase().replaceFirstChar { it.uppercase() },
                        color = if (on) BG else TEXT, fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (on) TEXT else CARD).clickable { big = key }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
                OutlinedButton(onClick = { obs?.close(); onLeave("") }, modifier = Modifier.padding(start = 6.dp).height(32.dp),
                    border = BorderStroke(1.dp, EDGE), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(w("disconnect", lang), color = DIM, fontSize = 12.sp)
                }
            }
            val closedPc = pcClosed
            val app = if (target.kind == "vmix") "vMix" else "OBS"
            if ((lost || obs == null) && (openedAt > 0 || closedPc != null)) Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD)
                    .border(1.dp, AMBER, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (openedAt > 0) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(w("pc_opening", lang).replace("{app}", app).replace("{pc}", closedPc?.name ?: target.host),
                        color = TEXT, fontSize = 14.sp, modifier = Modifier.weight(1f))
                } else if (closedPc != null) {
                    Text(w("pc_closed", lang).replace("{app}", app).replace("{pc}", closedPc.name),
                        color = TEXT, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        openedAt = System.currentTimeMillis()
                        scope.launch { if (!PcHelper.open(target.host, target.kind)) openedAt = 0L }
                    }, modifier = Modifier.padding(start = 8.dp)) {
                        Text("▶  " + w("pc_open", lang).replace("{app}", app), fontWeight = FontWeight.Bold)
                    }
                }
            }
            // vMix: nothing is heard on the stream
            masterProblem?.let { why ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (stream.active) RED else Color(0xFF4A3A14))
                        .border(1.dp, if (stream.active) RED else AMBER, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("🔇  " + w("mw_$why", lang), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f))
                    if (why == "muted") Button(onClick = { act { masterAudioOn() } }, modifier = Modifier.padding(start = 8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)) { Text(w("mw_turn_on", lang), fontWeight = FontWeight.Bold) }
                    else if (tab != "audio") TextButton(onClick = { tab = "audio" }) {
                        Text(w("mw_open", lang), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            when (tab) {
                "switch" -> SwitcherTab(lang, scenes, program, preview, images, big, stream.active,
                    canTake = obs != null && !lost && preview != null && preview != program,
                    onBig = { big = if (big == it) "both" else it }, onChoose = ::choose, onCut = ::cut,
                    onTake = ::take, onStudio = { val on = !scenes.studio; act { setStudioMode(on) } },
                    showStudio = target.kind != "vmix",
                    onOverlay = { ch, s ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        act { toggleOverlay(ch, s) }
                    },
                    onSound = ::sound,
                    noPicture = w(if ((obs as? Vmix)?.pictures == false) "no_picture_vmix" else "no_picture", lang))
                "audio" -> AudioTab(lang, meters, audio, listener, target.kind, scenes.sound, ::sound) {
                    val o = obs
                    if (listener.on) listener.stop() else if (o != null) listener.start(o, target.host)
                }
                "screens" -> ScreensTab(lang, obs)
                "help" -> HelpPage(lang, target.kind)
                "about" -> AboutPage(lang, LocalContext.current as ComponentActivity)
                else -> StreamTab(lang, stream, obs != null && !lost,
                    onStart = { act { startStream() } }, onStop = { act { stopStream() } }, mixer = obs)
            }
        }
        // tabs
        Row(Modifier.fillMaxWidth().background(CARD).padding(vertical = 4.dp)) {
            for ((key, icon) in listOf("switch" to "▣", "audio" to "🔊", "screens" to "🖥", "stream" to "●",
                    "help" to "?", "about" to "ⓘ")) {
                val on = tab == key
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { tab = key }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(icon, fontSize = 18.sp, color = if (key == "stream" && stream.active) RED else if (on) GREEN else DIM)
                    Text(w("tab_$key", lang), fontSize = 11.sp, color = if (on) TEXT else DIM, maxLines = 1,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.SwitcherTab(lang: String, scenes: SceneList, program: String?, preview: String?,
                                    images: Map<String, Bitmap>, big: String, onAir: Boolean, canTake: Boolean,
                                    onBig: (String) -> Unit, onChoose: (String) -> Unit, onCut: (String) -> Unit,
                                    onTake: () -> Unit, onStudio: () -> Unit,
                                    showStudio: Boolean = true, noPicture: String = w("no_picture", lang),
                                    onOverlay: (Int, String) -> Unit = { _, _ -> },
                                    onSound: (String, Boolean, Boolean) -> Unit = { _, _, _ -> }) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val programView: @Composable (Modifier) -> Unit = { m ->
        Screen(m, w("program", lang) + (program?.let { "  •  $it" } ?: ""),
            if (onAir) w("on_air", lang) else "", RED, program?.let { images[it] }, noPicture) { onBig("program") }
    }
    val previewView: @Composable (Modifier) -> Unit = { m ->
        Screen(m, w("preview", lang) + (preview?.let { "  •  $it" } ?: ""), "", GREEN,
            preview?.let { images[it] }, noPicture) { onBig("preview") }
    }
    val width = LocalConfiguration.current.screenWidthDp
    val sceneRow: @Composable (Modifier) -> Unit = { m ->
        LazyRow(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(scenes.names, key = { it }) { s ->
                SceneTile(Modifier.width(if (scenes.names.size <= 3) ((width - 36) / maxOf(1, scenes.names.size)).dp.coerceAtMost(220.dp) else 124.dp),
                    s, images[s], when (s) { program -> RED; preview -> GREEN; else -> EDGE },
                    onTap = { onChoose(s) }, onHold = { onCut(s) },
                    overlays = scenes.overlays?.let { o -> (1..Vmix.OVERLAYS).map { o[it] == s } },
                    onOverlay = { onOverlay(it, s) }, sound = scenes.sound?.get(s), lang = lang,
                    onSound = { master, on -> onSound(s, master, on) })
            }
        }
    }
    val takeButton: @Composable (Modifier) -> Unit = { m ->
        Button(
            onClick = onTake, enabled = canTake, modifier = m, shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = RED, contentColor = Color.White,
                disabledContainerColor = Color(0xFF3A2A2D), disabledContentColor = Color(0xFF9A8A8B))
        ) {
            Text(w("take", lang), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
    when {
        big == "program" -> programView(Modifier.fillMaxWidth().weight(1f))
        big == "preview" -> previewView(Modifier.fillMaxWidth().weight(1f))
        landscape -> Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            previewView(Modifier.weight(1f).fillMaxHeight())
            programView(Modifier.weight(1f).fillMaxHeight())
        }
        else -> Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            programView(Modifier.fillMaxWidth().weight(1f))
            previewView(Modifier.fillMaxWidth().weight(1f))
        }
    }
    if (landscape) {
        Row(Modifier.fillMaxWidth().height(if (scenes.overlays != null) 152.dp else 96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sceneRow(Modifier.weight(3f).fillMaxHeight())
            takeButton(Modifier.weight(1.2f).fillMaxHeight())
        }
    } else {
        sceneRow(Modifier.fillMaxWidth().height(if (scenes.overlays != null) 160.dp else 100.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (showStudio) {
                Text(w(if (scenes.studio) "studio_on" else "studio_off", lang), color = DIM, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(CARD).clickable { onStudio() }
                        .padding(horizontal = 8.dp, vertical = 5.dp))
                Spacer(Modifier.width(8.dp))
            }
            takeButton(Modifier.weight(1f).height(62.dp))
        }
        Text(w(if (scenes.overlays != null) "hint_vmix" else "hint", lang), color = DIM, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ListenCard(lang: String, listener: Listener, kind: String, masterDb: Double, onListen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD)
            .border(1.dp, if (listener.state == "playing") GREEN else EDGE, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = onListen, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(
                containerColor = if (listener.on) RED else GREEN, contentColor = if (listener.on) Color.White else Color.Black)) {
            Text(if (listener.on) "■  " + w("listen_stop", lang) else "🎧  " + w("listen", lang), fontWeight = FontWeight.Bold)
        }
        when (listener.state) {
            "" -> Text(w("listen_note_$kind", lang), color = DIM, fontSize = 12.sp, lineHeight = 16.sp)
            "starting" -> Text(w("listen_starting", lang), color = DIM, fontSize = 13.sp)
            "playing" -> {
                Meter(listener.left, false)
                Meter(listener.right, false)
                val v = listener.verdict
                // vMix mixes sound but does not play it on the PC: say so instead of "no sound"
                val key = if (v == "none" && kind == "vmix" && masterDb > -50) "lv_vmix_quiet_pc" else "lv_$v"
                Text(w(key, lang), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    color = when (v) { "" -> DIM; "good" -> GREEN; else -> AMBER })
            }
            else -> Text(w(listener.state, lang).replace("{x}", Obs.HELPER_URL), color = AMBER, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun ColumnScope.AudioTab(lang: String, meters: List<Pair<String, Double>>, audio: Map<String, Pair<Boolean, Double>>,
                                 listener: Listener, kind: String, sound: Map<String, Sound>?,
                                 onSound: (String, Boolean, Boolean) -> Unit, onListen: () -> Unit) {
    ListenCard(lang, listener, kind, meters.firstOrNull { it.first == "Master" }?.second ?: -100.0, onListen)
    Text(w("audio_title", lang), color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(w("audio_note", lang), color = DIM, fontSize = 12.sp)
    if (meters.isEmpty()) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Text(w("audio_none", lang), color = DIM, textAlign = TextAlign.Center)
        }
        return
    }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((name, db) in meters) {
            val (muted, fader) = audio[name] ?: (false to 0.0)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = TEXT, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (muted) {
                        Text(w("muted", lang), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(RED)
                                .padding(horizontal = 7.dp, vertical = 3.dp))
                    } else {
                        Text(if (fader <= -99) "-∞ dB" else String.format(Locale.US, "%.1f dB", fader),
                            color = DIM, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Meter(db, muted)
                Spacer(Modifier.height(4.dp))
                Text(if (db <= -60) w("silent", lang) else String.format(Locale.US, "%.0f dB", db),
                    color = if (db <= -60 && !muted) AMBER else DIM, fontSize = 11.sp)
                sound?.get(name)?.takeIf { it.has }?.let { s ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((master, on, word) in listOf(
                            Triple(false, s.on, if (s.on) "vm_audio_on" else "vm_audio_off"),
                            Triple(true, s.master, if (s.master) "vm_master_on" else "vm_master_off"))) {
                            Text(w(word, lang), color = if (on) Color.Black else TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (on) GREEN else EDGE)
                                    .clickable { onSound(name, master, !on) }.padding(vertical = 10.dp))
                        }
                    }
                }
            }
        }
    }
}

/** A level bar from -60 dB to 0 dB: green, then yellow from -20, red from -9 (like OBS). */
@Composable
private fun Meter(db: Double, muted: Boolean) {
    val fill = ((db + 60) / 60).coerceIn(0.0, 1.0).toFloat()
    Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF0B0E13))) {
        Row(Modifier.fillMaxSize()) {
            val zones = listOf(0f to 40f / 60f, 40f / 60f to 51f / 60f, 51f / 60f to 1f)
            val colors = if (muted) listOf(Color(0xFF555B66), Color(0xFF666A70), Color(0xFF777A80))
            else listOf(GREEN, AMBER, RED)
            for ((i, z) in zones.withIndex()) {
                val part = ((minOf(fill, z.second) - z.first) / (z.second - z.first)).coerceIn(0f, 1f)
                Box(Modifier.weight(z.second - z.first).fillMaxHeight()) {
                    if (part > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(colors[i]))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.StreamTab(lang: String, s: StreamInfo, connected: Boolean,
                                  onStart: () -> Unit, onStop: () -> Unit, mixer: Mixer? = null) {
    var asking by remember { mutableStateOf<String?>(null) }     // "start" / "stop"
    var keyOpen by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<Pair<Long, Long>?>(null) }   // time, bytes
    var kbps by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(s.bytes, s.active) {
        if (!s.active) { last = null; kbps = null; return@LaunchedEffect }
        val now = System.currentTimeMillis()
        last?.let { (t, b) -> if (now > t && s.bytes >= b) kbps = (s.bytes - b) * 8.0 / (now - t) }
        last = now to s.bytes
    }
    LaunchedEffect(s.active) { waiting = false }

    Spacer(Modifier.height(10.dp))
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (s.active) Color(0xFF4A1518) else CARD)
            .border(2.dp, if (s.active) RED else EDGE, RoundedCornerShape(14.dp)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when {
                    s.reconnecting -> w("reconnecting", lang)
                    s.active -> "● " + w("live", lang)
                    else -> w("not_live", lang)
                },
                color = when { s.reconnecting -> AMBER; s.active -> RED; else -> DIM },
                fontSize = 30.sp, fontWeight = FontWeight.Bold
            )
            if (s.active) {
                Spacer(Modifier.height(6.dp))
                Text(s.timecode.substringBefore('.'), color = TEXT, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    if (s.active && s.detailed) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(Modifier.weight(1f), w("bitrate", lang), kbps?.let { String.format(Locale.US, "%.0f kbps", it) } ?: "…")
            val lostPct = if (s.total > 0) 100.0 * s.skipped / s.total else 0.0
            Stat(Modifier.weight(1f), w("dropped", lang), String.format(Locale.US, "%d (%.1f%%)", s.skipped, lostPct),
                if (lostPct >= 1) AMBER else TEXT)
        }
    }
    Spacer(Modifier.weight(1f))
    if (mixer != null) {
        OutlinedButton(onClick = { keyOpen = true }, enabled = connected, modifier = Modifier.fillMaxWidth().height(50.dp),
            border = BorderStroke(1.dp, EDGE), shape = RoundedCornerShape(12.dp)) {
            Text("🔑  " + w("stream_key", lang), color = TEXT, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
    }
    Button(
        onClick = { asking = if (s.active) "stop" else "start" },
        enabled = connected && !waiting, modifier = Modifier.fillMaxWidth().height(70.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (s.active) RED else GREEN,
            contentColor = Color.White, disabledContainerColor = EDGE, disabledContentColor = DIM)
    ) {
        Text(w(if (waiting) "please_wait" else if (s.active) "end_stream" else "start_stream", lang),
            fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
    Text(w(if (mixer?.kind == "vmix") "stream_note_vmix" else "stream_note", lang), color = DIM, fontSize = 12.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth())

    asking?.let { what ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(w(if (what == "start") "sure_start" else "sure_end", lang), fontWeight = FontWeight.Bold) },
            text = { Text(w(if (what == "start") "sure_start_note" else "sure_end_note", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        asking = null
                        waiting = true
                        if (what == "start") onStart() else onStop()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (what == "start") GREEN else RED,
                        contentColor = Color.White)
                ) { Text(w(if (what == "start") "yes_start" else "yes_end", lang), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text(w("cancel", lang)) } },
            containerColor = CARD, titleContentColor = TEXT, textContentColor = DIM
        )
    }
    // give up waiting if OBS did not change within 15 s (the button comes back)
    LaunchedEffect(waiting) { if (waiting) { delay(15000); waiting = false } }

    if (keyOpen && mixer != null) StreamKeyDialog(lang, mixer, s.active) { keyOpen = false }
}

/** Server and stream key, sent to OBS or vMix. */
@Composable
private fun StreamKeyDialog(lang: String, mixer: Mixer, live: Boolean, onClose: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("obs_remote", Context.MODE_PRIVATE)
    val scope = rememberCoroutineScope()
    val vmix = mixer.kind == "vmix"
    var service by remember { mutableStateOf("") }
    var server by remember { mutableStateOf(if (vmix) prefs.getString("vmix_server", "") ?: "" else "") }
    var key by remember { mutableStateOf(if (vmix) prefs.getString("vmix_key", "") ?: "" else "") }
    var show by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(!vmix) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Color>?>(null) }
    LaunchedEffect(mixer) {
        if (vmix) return@LaunchedEffect
        try {
            mixer.streamTarget()?.let { service = it.service; server = it.server; key = it.key }
        } catch (_: Exception) {
        }
        loading = false
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(w("stream_key", lang), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                if (service.isNotEmpty()) Text(w("stream_service", lang).replace("{x}", service), color = TEXT, fontSize = 13.sp)
                OutlinedTextField(server, { server = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(w("stream_server", lang)) },
                    placeholder = { Text("rtmp://...", color = DIM) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(key, { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(w("stream_key_field", lang)) },
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = { TextButton(onClick = { show = !show }) { Text(w(if (show) "hide_key" else "show_key", lang)) } })
                Text(w(if (vmix) "stream_key_note_vmix" else "stream_key_note", lang), color = DIM, fontSize = 12.sp, lineHeight = 15.sp)
                if (live) Text(w("stream_key_live", lang), color = AMBER, fontSize = 12.sp)
                message?.let { (m, c) -> Text(m, color = c, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        message = try {
                            mixer.setStreamTarget(server, key)
                            if (vmix) prefs.edit().putString("vmix_server", server.trim()).putString("vmix_key", key.trim()).apply()
                            w("stream_key_saved", lang).replace("{x}", if (vmix) "vMix" else "OBS") to GREEN
                        } catch (e: Exception) {
                            w("stream_key_failed", lang).replace("{x}", e.message ?: "") to RED
                        }
                        busy = false
                    }
                },
                enabled = !busy && !loading && key.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = GREEN, contentColor = Color.White)
            ) { Text(w("save", lang), fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(w("close", lang)) } },
        containerColor = CARD, titleContentColor = TEXT, textContentColor = DIM
    )
}

@Composable
private fun ColumnScope.ScreensTab(lang: String, obs: Mixer?) {
    val vmix = obs?.kind == "vmix"
    val scope = rememberCoroutineScope()
    var monitors by remember { mutableStateOf<List<Monitor>?>(null) }
    var message by remember { mutableStateOf("") }
    var round by remember { mutableIntStateOf(0) }
    var helper by remember { mutableStateOf<Boolean?>(null) }
    var canvas by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(obs, round) {
        monitors = try { obs?.monitors() } catch (_: Exception) { emptyList() }
        helper = try { obs?.hasHelper() } catch (_: Exception) { false }
        canvas = try { obs?.canvas() ?: (0 to 0) } catch (_: Exception) { 0 to 0 }
    }
    fun hide() {
        val o = obs ?: return
        scope.launch {
            message = try {
                o.closeProjectors()
                w("hidden", lang)
            } catch (e: Exception) {
                w("hide_failed", lang).replace("{x}", e.message ?: "")
            }
        }
    }
    fun open(index: Int, label: String) {
        val o = obs ?: return
        scope.launch {
            message = try {
                o.programProjector(index)
                w("opened", lang).replace("{x}", label)
            } catch (e: Exception) {
                w("open_failed", lang).replace("{x}", e.message ?: "")
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(w("screens_title", lang), color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f))
        TextButton(onClick = { round++ }) { Text(w("refresh", lang)) }
    }
    Text(w(if (vmix) "screens_note_vmix" else "screens_note", lang), color = DIM, fontSize = 12.sp)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val list = monitors
        if (list == null) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else if (list.isEmpty()) {
            Text(w("no_screens", lang), color = AMBER)
        }
        list?.forEach { m ->
            val vmixDecides = vmix && m.index == Vmix.VMIX_DECIDES
            val label = when {
                vmixDecides -> w("vmix_fullscreen", lang)
                vmix -> w("screen_n", lang).replace("{n}", "${m.index}") + "  ${m.width}×${m.height}"
                else -> "${m.name}  ${m.width}×${m.height}"
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("🖥", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, color = TEXT, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    if (m.main) Text(w(if (vmix) "main_screen_vmix" else "main_screen", lang), color = AMBER, fontSize = 12.sp)
                    if (vmixDecides) Text(w("vmix_fullscreen_note", lang), color = DIM, fontSize = 12.sp)
                    else if (vmix) Text(w("vmix_on_top", lang), color = DIM, fontSize = 12.sp)
                    if (canvas.first in 1 until minOf(m.width, 1920))
                        Text(w("soft", lang).replace("{c}", "${canvas.first}×${canvas.second}"),
                            color = DIM, fontSize = 11.sp, lineHeight = 14.sp)
                }
                Button(onClick = { open(m.index, label) }, enabled = obs != null,
                    colors = ButtonDefaults.buttonColors(containerColor = RED, contentColor = Color.White)) {
                    Text(w("show_here", lang), fontWeight = FontWeight.Bold)
                }
            }
        }
        if (!vmix) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("▭", fontSize = 30.sp, color = TEXT)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(w("window", lang), color = TEXT, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(w("window_note", lang), color = DIM, fontSize = 12.sp)
            }
            Button(onClick = { open(-1, w("window", lang)) }, enabled = obs != null) {
                Text(w("open_window", lang), fontWeight = FontWeight.Bold)
            }
        }
        if (helper == true) {
            Button(onClick = { hide() }, enabled = obs != null, modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CARD, contentColor = TEXT)) {
                Text("✕  " + w(if (vmix) "hide_vmix" else "hide_all", lang), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        if (message.isNotEmpty()) Text(message, color = GREEN, fontWeight = FontWeight.SemiBold)
        if (helper == false) Text(w("need_helper", lang).replace("{x}", Obs.HELPER_URL), color = AMBER, fontSize = 12.sp)
        if (!vmix) Text(w("close_note", lang), color = DIM, fontSize = 12.sp)
        if (list?.any { it.index == Vmix.VMIX_DECIDES } == true)
            Text(w("vmix_choose_tip", lang), color = AMBER, fontSize = 12.sp)
    }
}

@Composable
private fun Stat(modifier: Modifier, label: String, value: String, color: Color = TEXT) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(CARD).padding(12.dp)) {
        Text(label, color = DIM, fontSize = 12.sp)
        Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DisposableEffectClose(onDispose: () -> Unit) {
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onDispose() } }
}

@Composable
private fun Screen(modifier: Modifier, label: String, badge: String, color: Color, image: Bitmap?,
                   empty: String, onTap: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(color).padding(3.dp).clickable { onTap() }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (badge.isNotEmpty()) Text(badge, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)).background(Color(0xFF05070A)),
            contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(image.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                Text(empty, color = DIM)
            }
        }
    }
}

@Composable
private fun SceneTile(modifier: Modifier, name: String, image: Bitmap?, color: Color,
                      onTap: () -> Unit, onHold: () -> Unit,
                      overlays: List<Boolean>? = null, onOverlay: (Int) -> Unit = {},
                      sound: Sound? = null, lang: String = "en", onSound: (Boolean, Boolean) -> Unit = { _, _ -> }) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(color).padding(3.dp)
            .pointerInput(name) { detectTapGestures(onTap = { onTap() }, onLongPress = { onHold() }) }
    ) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF05070A)),
            contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(image.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text("–", color = DIM)
            }
        }
        Text(name, color = if (color == EDGE) TEXT else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, start = 2.dp, end = 2.dp))
        // vMix overlay buttons 1 2 3 4: lit while this input is on that overlay
        if (overlays != null) Row(Modifier.fillMaxWidth().height(26.dp).padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            overlays.forEachIndexed { i, on ->
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                        .background(if (on) AMBER else Color(0xFF05070A)).clickable { onOverlay(i + 1) },
                    contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = if (on) Color.Black else TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        // vMix's Audio button (green = on) and M (its sound goes to Master, the stream)
        if (sound != null) Row(Modifier.fillMaxWidth().height(30.dp).padding(top = 3.dp)
                .clip(RoundedCornerShape(5.dp)).background(BG).padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (!sound.has) Text(w("vm_no_audio", lang), color = DIM, fontSize = 11.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
            else {
                Box(Modifier.weight(3f).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                        .background(if (sound.on) GREEN else Color(0xFF05070A)).clickable { onSound(false, !sound.on) },
                    contentAlignment = Alignment.Center) {
                    Text((if (sound.on) "🔊 " else "🔇 ") + w("vm_audio", lang), color = if (sound.on) Color.Black else TEXT,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                        .background(if (sound.master) GREEN else Color(0xFF05070A)).clickable { onSound(true, !sound.master) },
                    contentAlignment = Alignment.Center) {
                    Text("M", color = if (sound.master) Color.Black else TEXT, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

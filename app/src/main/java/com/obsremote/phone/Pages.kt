package com.obsremote.phone

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Locale

// ---- language ---------------------------------------------------------------------------------
/** "auto" follows the phone, "en" or "ar" is the user's choice from the About page. */
object AppLang {
    var choice by mutableStateOf("auto")
    private const val KEY = "lang"

    fun load(ctx: Context) {
        choice = ctx.getSharedPreferences("obs_remote", Context.MODE_PRIVATE).getString(KEY, "auto") ?: "auto"
    }

    fun set(ctx: Context, value: String) {
        choice = value
        ctx.getSharedPreferences("obs_remote", Context.MODE_PRIVATE).edit().putString(KEY, value).apply()
    }

    val lang: String
        get() = when (choice) {
            "en", "ar" -> choice
            else -> if (Locale.getDefault().language == "ar") "ar" else "en"
        }
}

// ---- what changed in each version (add the new version at the top on every release) ----------
private class Change(val version: String, val en: List<String>, val ar: List<String>)

private val CHANGES = listOf(
    Change("2.6",
        listOf("Audio tab: \"Listen on the phone\" plays the sound of vMix, or the sound OBS sends to the stream, in full quality. It also says if the sound is good, too quiet, distorted, or only on one side.",
            "vMix: a warning on every tab when Master has no sound (muted, at zero, no input on, or silent for 10 seconds).",
            "vMix: every input now has its Audio button (sound on or off) and its M button (its sound goes to the stream).",
            "Listening needs PC helper 9. Helper 8 updates to it by itself. For OBS, close and open OBS once after that."),
        listOf("تبويب الصوت: زر \"استمع من الموبايل\" يشغّل صوت vMix، أو الصوت الذي يرسله OBS إلى البث، بجودة كاملة. ويخبرك أيضاً لو الصوت جيد أو منخفض جداً أو مشوّه أو في جهة واحدة فقط.",
            "vMix: تحذير في كل التبويبات عندما لا يوجد صوت في Master (مكتوم، أو مستواه صفر، أو لا يوجد مدخل مفتوح، أو صامت لمدة 10 ثوانٍ).",
            "vMix: كل مدخل له الآن زر الصوت (تشغيل أو إيقاف) وزر M (صوته يصل إلى البث).",
            "الاستماع يحتاج أداة الكمبيوتر 9. الأداة 8 تحدّث نفسها إليها وحدها. مع OBS أغلقه وافتحه مرة واحدة بعد ذلك.")),
    Change("2.5",
        listOf("The PC helper now updates itself: when the app finds it on the Wi-Fi, it asks it to get the newest version from the Stream Control releases and restart. Install the new helper by hand once (version 8); after that it stays up to date."),
        listOf("أداة الكمبيوتر تحدّث نفسها الآن: عندما يجدها التطبيق على الواي فاي يطلب منها أن تجلب أحدث إصدار من صفحة إصدارات Stream Control وتعيد التشغيل. ثبّت الأداة الجديدة يدوياً مرة واحدة (الإصدار 8)، وبعدها تبقى محدّثة.")),
    Change("2.4",
        listOf("No more typing the OBS password: when the Stream Control PC helper is running on the OBS PC, the app gets the password from OBS by itself. Download the new helper from the Releases page.",
            "If the OBS password is changed later, the app picks up the new one by itself too."),
        listOf("لا حاجة لكتابة كلمة سر OBS: لو أداة Stream Control تعمل على كمبيوتر OBS، يأخذ التطبيق كلمة السر من OBS وحده. نزّل الأداة الجديدة من صفحة الإصدارات.",
            "لو تغيّرت كلمة سر OBS لاحقاً، يأخذ التطبيق الجديدة وحده أيضاً.")),
    Change("2.3",
        listOf("vMix pictures on another PC: the PC helper now lets the phone through Windows Firewall by itself (Windows asks once, press Yes). Before, the firewall could block the pictures even with the helper running.",
            "The helper window shows a test address to open in the phone's browser."),
        listOf("صور vMix على كمبيوتر آخر: أداة الكمبيوتر تسمح الآن للموبايل في الجدار الناري لويندوز وحدها (يسأل ويندوز مرة واحدة، اضغط Yes). قبل ذلك كان الجدار الناري قد يمنع الصور حتى مع تشغيل الأداة.",
            "نافذة الأداة تعرض عنوان اختبار تفتحه في متصفح الموبايل.")),
    Change("2.2",
        listOf("New download page: github.com/AlberBM/Universal-Streaming-Remote-Control/releases (updates and PC helpers come from there).",
            "Open vMix from the phone now opens the vMix preset you used last (needs the newest PC helper)."),
        listOf("صفحة تحميل جديدة: github.com/AlberBM/Universal-Streaming-Remote-Control/releases (التحديثات وأدوات الكمبيوتر من هناك).",
            "زر فتح vMix من الموبايل يفتح الآن آخر ملف vMix (preset) استخدمته (يحتاج أحدث أداة كمبيوتر).")),
    Change("2.1",
        listOf("Open OBS or vMix on the PC from the phone: when it is closed, the start screen shows an \"Open OBS\" / \"Open vMix\" button. The app waits until it is ready and connects (needs the PC helper running on the PC)."),
        listOf("افتح OBS أو vMix على الكمبيوتر من الموبايل: لو كان مغلقاً، يظهر في شاشة البداية زر \"افتح OBS\" / \"افتح vMix\". التطبيق ينتظر حتى يجهز ثم يتصل (يحتاج أداة الكمبيوتر شغالة على الكمبيوتر).")),
    Change("2.0",
        listOf("Stream tab: Stream key button - type the stream key (and server) on the phone and save it to OBS or vMix."),
        listOf("تبويب البث: زر مفتاح البث - اكتب مفتاح البث (والسيرفر) على الموبايل واحفظه في OBS أو vMix.")),
    Change("1.9",
        listOf("vMix: choose which screen shows the Program. It fills the whole screen and stays on top of every window (needs the new vMix picture helper).",
            "vMix pictures are faster: Program, Preview and the small pictures come at the same time.",
            "New name: Stream Control."),
        listOf("vMix: اختر الشاشة التي يظهر عليها البرنامج. يملأ الشاشة كلها ويبقى فوق كل النوافذ (يحتاج أداة صور vMix الجديدة).",
            "صور vMix أسرع: البرنامج والمعاينة والصور الصغيرة تأتي معاً.",
            "اسم جديد: Stream Control.")),
    Change("1.8",
        listOf("vMix: overlay buttons 1 2 3 4 under every input, like in vMix (e.g. for a logo). Orange = on.",
            "vMix: the Program picture shows the overlays too (needs the new vMix picture helper from this version).",
            "Help tab has two guides: OBS and vMix.",
            "The phone's Back button returns to the Switcher tab.",
            "New name: Stream Control (was OBS Remote)."),
        listOf("vMix: أزرار Overlay ‏1 2 3 4 تحت كل مدخل مثل vMix (مثلاً للشعار). البرتقالي = ظاهر.",
            "vMix: صورة البرنامج تُظهر الطبقات أيضاً (تحتاج أداة صور vMix الجديدة من هذا الإصدار).",
            "تبويب المساعدة فيه دليلان: OBS و vMix.",
            "زر الرجوع في الموبايل يعيدك إلى تبويب المشاهد.",
            "اسم جديد: Stream Control (كان OBS Remote).")),
    Change("1.7.1",
        listOf("Fixed: the app froze and closed when connected to vMix without the picture helper.",
            "vMix pictures start by themselves when the picture helper is opened later."),
        listOf("إصلاح: التطبيق كان يتوقف ويُغلق عند الاتصال بـ vMix بدون أداة الصور.",
            "صور vMix تظهر تلقائياً عند فتح أداة الصور لاحقاً.")),
    Change("1.7",
        listOf("Works with vMix too: the app finds OBS and vMix on the Wi-Fi.",
            "vMix: switch inputs, TAKE, sound levels, start/end stream, Fullscreen output on/off.",
            "vMix live pictures with the small vMix picture helper on the PC."),
        listOf("يعمل مع vMix أيضاً: التطبيق يجد OBS و vMix على الشبكة.",
            "vMix: التبديل بين المدخلات، إرسال للبث، مستويات الصوت، بدء/إنهاء البث، تشغيل/إيقاف الشاشة الكاملة.",
            "صور vMix المباشرة باستخدام أداة صور vMix الصغيرة على الكمبيوتر.")),
    Change("1.6",
        listOf("New About page: version, what changed, check for updates.",
            "Choose the app language: English or Arabic.",
            "New How to use page: first-time steps and how to install the PC helper."),
        listOf("صفحة جديدة \"حول\": الإصدار، ما الجديد، والبحث عن تحديثات.",
            "اختيار لغة التطبيق: العربية أو الإنجليزية.",
            "صفحة جديدة \"طريقة الاستخدام\": خطوات أول مرة وطريقة تثبيت أداة الكمبيوتر.")),
    Change("1.5",
        listOf("Smaller app: updates download 1.5 MB instead of 7 MB."),
        listOf("تطبيق أصغر: التحديث 1.5 ميجا بدلاً من 7 ميجا.")),
    Change("1.4",
        listOf("Hide projectors from the phone (needs the PC helper, installed once).",
            "Warns when OBS draws smaller than the screen, which makes the picture blurry."),
        listOf("إخفاء العرض من الموبايل (يحتاج أداة الكمبيوتر، تُثبّت مرة واحدة).",
            "تنبيه عندما يرسم OBS بدقة أقل من الشاشة، مما يجعل الصورة غير واضحة.")),
    Change("1.3",
        listOf("Screens tab: show the Program on a PC screen or in a window.",
            "Update the app from inside the app."),
        listOf("تبويب الشاشات: عرض البرنامج على شاشة الكمبيوتر أو في نافذة.",
            "تحديث التطبيق من داخل التطبيق.")),
    Change("1.2",
        listOf("Smooth pictures with no buffering.",
            "Audio tab: live sound levels.",
            "Stream tab: start and end the stream, with an \"Are you sure?\" question."),
        listOf("صور سلسة بدون تقطيع.",
            "تبويب الصوت: مستويات الصوت مباشرة.",
            "تبويب البث: بدء وإنهاء البث مع سؤال \"هل أنت متأكد؟\".")),
    Change("1.1",
        listOf("Connect by scanning OBS's QR code, no typing the password."),
        listOf("الاتصال بمسح رمز QR من OBS بدون كتابة كلمة السر.")),
    Change("1.0",
        listOf("First version: Preview and Program from your phone, with OBS's own scenes, and TAKE."),
        listOf("الإصدار الأول: المعاينة والبرنامج على الموبايل بمشاهد OBS نفسها، وزر إرسال للبث.")),
)

private val P = mapOf(
    "about" to ("About" to "حول"),
    "help" to ("How to use" to "طريقة الاستخدام"),
    "back" to ("Back" to "رجوع"),
    "version" to ("Version {v}" to "الإصدار {v}"),
    "created" to ("Created by: Alber BM" to "إعداد: Alber BM"),
    "language" to ("App language" to "لغة التطبيق"),
    "lang_auto" to ("Phone language" to "لغة الموبايل"),
    "updates" to ("Updates" to "التحديثات"),
    "check" to ("Check for updates" to "ابحث عن تحديثات"),
    "checking" to ("Checking..." to "جارٍ البحث..."),
    "latest" to ("You have the latest version." to "لديك أحدث إصدار."),
    "check_failed" to ("Could not check. Is the phone online?" to "تعذر البحث. هل الموبايل متصل بالإنترنت؟"),
    "available" to ("Version {v} is available" to "الإصدار {v} متاح"),
    "update_now" to ("Update now" to "حدّث الآن"),
    "downloading" to ("Downloading... {p}%" to "جارٍ التنزيل... {p}%"),
    "changes" to ("What's new" to "ما الجديد"),
    "this_version" to ("installed" to "المثبّت"),
)

private fun p(key: String, lang: String): String {
    val v = P[key] ?: return key
    return if (lang == "ar") v.second else v.first
}

@Composable
private fun Heading(text: String) {
    Text(text, color = TEXT, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

// ---- About ------------------------------------------------------------------------------------
@Composable
fun ColumnScope.AboutPage(lang: String, activity: ComponentActivity) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = Updater.installedName(ctx)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card {
            Text("Stream Control", color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(p("version", lang).replace("{v}", installed), color = DIM, fontSize = 15.sp)
            Text(p("created", lang), color = GREEN, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }

        Heading(p("language", lang))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((key, label) in listOf("en" to "English", "ar" to "العربية", "auto" to p("lang_auto", lang))) {
                val on = AppLang.choice == key
                Text(label, color = if (on) BG else TEXT, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) GREEN else CARD)
                        .clickable { AppLang.set(ctx, key) }.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }

        Heading(p("updates", lang))
        Card {
            val rel = UpdateUi.release
            when (UpdateUi.status) {
                "available", "downloading", "permission", "failed" -> if (rel != null) {
                    Text(p("available", lang).replace("{v}", rel.name), color = GREEN, fontWeight = FontWeight.Bold)
                    Text(if (lang == "ar") rel.notesAr else rel.notes, color = DIM, fontSize = 13.sp)
                    if (UpdateUi.status == "downloading")
                        Text(p("downloading", lang).replace("{p}", "${(UpdateUi.progress * 100).toInt()}"), color = TEXT)
                    else Button(onClick = { scope.launch { UpdateUi.update(activity) } },
                        colors = ButtonDefaults.buttonColors(containerColor = GREEN, contentColor = BG)) {
                        Text(p("update_now", lang), fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    OutlinedButton(onClick = { scope.launch { UpdateUi.check(ctx, manual = true) } },
                        enabled = UpdateUi.status != "checking") {
                        Text(p(if (UpdateUi.status == "checking") "checking" else "check", lang), color = TEXT)
                    }
                    if (UpdateUi.status == "latest") Text(p("latest", lang), color = GREEN, fontSize = 13.sp)
                    if (UpdateUi.status == "check_failed") Text(p("check_failed", lang), color = AMBER, fontSize = 13.sp)
                }
            }
        }

        Heading(p("changes", lang))
        for (c in CHANGES) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p("version", lang).replace("{v}", c.version), color = TEXT, fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (c.version == installed) Text(p("this_version", lang), color = BG, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(5.dp))
                            .background(GREEN).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                for (line in if (lang == "ar") c.ar else c.en) Text("•  $line", color = DIM, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.size(8.dp))
    }
}

// ---- How to use -------------------------------------------------------------------------------
private class Step(val title: Pair<String, String>, val lines: List<Pair<String, String>>)

private val STEPS = listOf(
    Step("Turn on OBS's remote control (once)" to "شغّل التحكم عن بُعد في OBS (مرة واحدة)", listOf(
        "Open OBS on the PC." to "افتح OBS على الكمبيوتر.",
        "Menu Tools > WebSocket Server Settings." to "من القائمة Tools > WebSocket Server Settings.",
        "Tick \"Enable WebSocket server\" and press Apply." to "فعّل \"Enable WebSocket server\" واضغط Apply.",
        "Keep this window: the next step uses its \"Show Connect Info\" button." to "اترك النافذة مفتوحة: الخطوة التالية تستخدم زر \"Show Connect Info\".")),
    Step("Connect the phone" to "اربط الموبايل", listOf(
        "Put the phone on the same Wi-Fi as the PC." to "اجعل الموبايل على نفس شبكة الواي فاي التي عليها الكمبيوتر.",
        "In OBS press \"Show Connect Info\". A QR code appears." to "في OBS اضغط \"Show Connect Info\". سيظهر رمز QR.",
        "In this app tap \"Scan QR code from OBS\" and point the camera at it. That's all." to "في هذا التطبيق اضغط \"امسح رمز QR من OBS\" ووجّه الكاميرا إليه. هذا كل شيء.",
        "No camera? Tap the OBS the app found, type the password from Connect Info, then Connect." to "بدون كاميرا؟ اضغط على OBS الذي وجده التطبيق، واكتب كلمة السر من Connect Info، ثم اتصال.",
        "Easiest: run the Stream Control PC helper on the OBS PC. Then just tap the OBS the app found and Connect: the password is filled in by itself." to "الأسهل: شغّل أداة Stream Control على كمبيوتر OBS. بعدها اضغط على OBS الذي وجده التطبيق ثم اتصال: كلمة السر تُكتب وحدها.",
        "Next time the app connects by itself." to "في المرات القادمة يتصل التطبيق وحده.")),
    Step("Switch cameras (Switcher tab)" to "التبديل بين الكاميرات (تبويب المشاهد)", listOf(
        "Red = Program (what is live). Green = Preview (what comes next)." to "الأحمر = البرنامج (ما على الهواء). الأخضر = المعاينة (ما سيأتي بعده).",
        "Tap a scene to put it in Preview, then press TAKE to send it live." to "اضغط على مشهد لوضعه في المعاينة، ثم اضغط \"إرسال للبث\" لإرساله للهواء.",
        "Hold a scene to switch to it straight away." to "اضغط مطولاً على مشهد للانتقال إليه فوراً.",
        "Tap a big picture to make it bigger." to "اضغط على صورة كبيرة لتكبيرها.")),
    Step("Check the sound (Audio tab)" to "تأكد من الصوت (تبويب الصوت)", listOf(
        "Talk or play something: the bars should move." to "تكلم أو شغّل شيئاً: يجب أن تتحرك الأشرطة.",
        "MUTED in red means that sound is off in OBS." to "كلمة MUTED بالأحمر تعني أن هذا الصوت مكتوم في OBS.",
        "\"Listen on the phone\" plays the sound OBS sends to the stream (the PC helper must be running and its OBS script installed: next steps). Use headphones near the microphones." to "\"استمع من الموبايل\" يشغّل الصوت الذي يرسله OBS إلى البث (يجب أن تكون أداة الكمبيوتر شغالة وسكربت OBS مثبتاً: الخطوات التالية). استخدم سماعة رأس قرب الميكروفونات.")),
    Step("Show the Program on a screen (Screens tab)" to "اعرض البرنامج على شاشة (تبويب الشاشات)", listOf(
        "Press \"Show Program\" next to a screen connected to the PC (for example the TV)." to "اضغط \"اعرض البرنامج\" بجانب شاشة متصلة بالكمبيوتر (مثل التلفزيون).",
        "Or \"Open window\" for a window you can move." to "أو \"افتح نافذة\" لنافذة يمكن تحريكها.",
        "To hide it from the phone, install the PC helper (next step)." to "لإخفائه من الموبايل، ثبّت أداة الكمبيوتر (الخطوة التالية).")),
    Step("Install the PC helper (once, to hide projectors)" to "ثبّت أداة الكمبيوتر (مرة واحدة، لإخفاء العرض)", listOf(
        "On the OBS PC open: github.com/AlberBM/Universal-Streaming-Remote-Control/releases" to "على كمبيوتر OBS افتح: github.com/AlberBM/Universal-Streaming-Remote-Control/releases",
        "Under the newest version download OBS-Remote-PC-Helper.zip." to "تحت أحدث إصدار نزّل OBS-Remote-PC-Helper.zip.",
        "Right-click the zip > Extract All > Extract." to "اضغط بالزر الأيمن على الملف > Extract All > Extract.",
        "Open the new folder and double-click \"Install OBS Remote helper\"." to "افتح المجلد الجديد واضغط مرتين على \"Install OBS Remote helper\".",
        "If Windows says \"Windows protected your PC\": More info > Run anyway." to "لو ظهر \"Windows protected your PC\": اضغط More info ثم Run anyway.",
        "If OBS is open it asks to close it: type Y and press Enter. OBS opens again by itself." to "لو OBS مفتوح سيطلب إغلاقه: اكتب Y واضغط Enter. سيفتح OBS مرة أخرى وحده.",
        "When it says Done, press any key." to "عندما يظهر Done اضغط أي زر.",
        "On the phone: Screens tab > Refresh. The \"Hide projectors\" button appears." to "على الموبايل: تبويب الشاشات > تحديث. سيظهر زر \"أخفِ العرض\".",
        "To open OBS from the phone: in the same folder double-click \"Start PC helper\" and keep its window open. Double-click \"Start PC helper with Windows\" once so it is always ready." to "لفتح OBS من الموبايل: في نفس المجلد اضغط مرتين على \"Start PC helper\" واترك نافذته مفتوحة. واضغط مرتين على \"Start PC helper with Windows\" مرة واحدة ليكون جاهزاً دائماً.",
        "Then, when OBS is closed, the start screen shows an \"Open OBS\" button." to "بعدها، لو OBS مغلق، يظهر في شاشة البداية زر \"افتح OBS\".")),
    Step("Start and end the stream (Stream tab)" to "بدء وإنهاء البث (تبويب البث)", listOf(
        "Uses the stream settings already saved in OBS." to "يستخدم إعدادات البث المحفوظة في OBS.",
        "New stream key? Press \"Stream key\", paste the key, Save. Keep the server to stay on the service chosen in OBS." to "مفتاح بث جديد؟ اضغط \"مفتاح البث\"، والصق المفتاح، ثم حفظ. اترك السيرفر كما هو للبقاء على الخدمة المختارة في OBS.",
        "The app asks \"Are you sure?\" before starting or ending." to "التطبيق يسأل \"هل أنت متأكد؟\" قبل البدء أو الإنهاء.")),
    Step("If something is wrong" to "لو حدثت مشكلة", listOf(
        "OBS not found: same Wi-Fi? OBS open? WebSocket server on? Windows may ask to allow OBS through the firewall: allow it." to "لم يُعثر على OBS: نفس الواي فاي؟ OBS مفتوح؟ خادم WebSocket مُفعّل؟ قد يطلب ويندوز السماح لـ OBS في الجدار الناري: اسمح له.",
        "Blurry picture on a screen: OBS Settings > Video > Base (Canvas) 1920x1080." to "صورة غير واضحة على الشاشة: OBS Settings > Video > Base (Canvas) على 1920x1080.",
        "Updates: About tab > Check for updates." to "التحديثات: تبويب حول > ابحث عن تحديثات.")),
)

private val VMIX_STEPS = listOf(
    Step("Turn on vMix's remote control (once)" to "شغّل التحكم عن بُعد في vMix (مرة واحدة)", listOf(
        "Open vMix on the PC." to "افتح vMix على الكمبيوتر.",
        "It is on by default: Settings > Web Controller, port 8088." to "مُفعّل افتراضياً: Settings > Web Controller، المنفذ 8088.",
        "If Windows asks to allow vMix through the firewall, press Allow." to "لو طلب ويندوز السماح لـ vMix في الجدار الناري اضغط Allow.")),
    Step("Connect the phone" to "اربط الموبايل", listOf(
        "Put the phone on the same Wi-Fi as the PC." to "اجعل الموبايل على نفس شبكة الواي فاي التي عليها الكمبيوتر.",
        "Tap the \"vMix\" the app found, then Connect." to "اضغط على \"vMix\" الذي وجده التطبيق، ثم اتصال.",
        "Username and password: only if you set them in vMix's Web Controller settings." to "اسم المستخدم وكلمة السر: فقط لو ضبطتهما في إعدادات Web Controller في vMix.",
        "Not found? Type the PC's address with :8088 at the end, e.g. 192.168.1.20:8088." to "لم يُعثر عليه؟ اكتب عنوان الكمبيوتر وفي آخره ‎:8088‎، مثل 192.168.1.20:8088.",
        "Next time the app connects by itself." to "في المرات القادمة يتصل التطبيق وحده.")),
    Step("Live pictures: the vMix picture helper (once)" to "الصور المباشرة: أداة صور vMix (مرة واحدة)", listOf(
        "vMix can't send pictures by itself, so a small helper runs on the vMix PC." to "vMix لا يرسل الصور وحده، لذلك تعمل أداة صغيرة على كمبيوتر vMix.",
        "On the vMix PC open: github.com/AlberBM/Universal-Streaming-Remote-Control/releases" to "على كمبيوتر vMix افتح: github.com/AlberBM/Universal-Streaming-Remote-Control/releases",
        "Under the newest version download OBS-Remote-vMix-Picture-Helper.zip." to "تحت أحدث إصدار نزّل OBS-Remote-vMix-Picture-Helper.zip.",
        "Right-click the zip > Extract All > Extract." to "اضغط بالزر الأيمن على الملف > Extract All > Extract.",
        "Double-click \"Start vMix picture helper\". If Windows protects it: More info > Run anyway." to "اضغط مرتين على \"Start vMix picture helper\". لو ظهر تحذير ويندوز: More info ثم Run anyway.",
        "The first time, Windows asks to let the helper through the firewall: press Yes. Keep its window open (minimised is fine)." to "في المرة الأولى يسأل ويندوز عن السماح للأداة في الجدار الناري: اضغط Yes. اترك نافذته مفتوحة (يمكن تصغيرها).",
        "Pictures appear on the phone within a few seconds." to "تظهر الصور على الموبايل خلال ثوانٍ.",
        "To start it with Windows: double-click \"Start with Windows\" in the same folder once." to "ليبدأ مع ويندوز: اضغط مرتين على \"Start with Windows\" في نفس المجلد مرة واحدة.",
        "The helper also lets the phone open vMix: when vMix is closed, the start screen shows an \"Open vMix\" button." to "الأداة تسمح أيضاً بفتح vMix من الموبايل: لو vMix مغلق، يظهر في شاشة البداية زر \"افتح vMix\".")),
    Step("Switch inputs (Switcher tab)" to "التبديل بين المدخلات (تبويب المشاهد)", listOf(
        "Red = Program (what is live). Green = Preview (what comes next)." to "الأحمر = البرنامج (ما على الهواء). الأخضر = المعاينة (ما سيأتي بعده).",
        "Tap an input to put it in Preview, then TAKE: it goes live with vMix's first transition." to "اضغط على مدخل لوضعه في المعاينة، ثم \"إرسال للبث\": ينتقل للهواء بأول انتقال في vMix.",
        "Hold an input to cut to it straight away." to "اضغط مطولاً على مدخل للانتقال إليه فوراً.",
        "1 2 3 4 under an input are vMix's overlay buttons (e.g. a logo). Tap to put it on, tap again to take it off. Orange = on." to "الأزرار 1 2 3 4 تحت المدخل هي أزرار Overlay في vMix (مثل الشعار). اضغط لإظهاره، واضغط مرة أخرى لإخفائه. البرتقالي = ظاهر.")),
    Step("Check the sound (Audio tab)" to "تأكد من الصوت (تبويب الصوت)", listOf(
        "Master and every input with sound have a level bar." to "الصوت الرئيسي (Master) وكل مدخل فيه صوت له شريط مستوى.",
        "MUTED in red means that sound is off in vMix." to "كلمة MUTED بالأحمر تعني أن هذا الصوت مكتوم في vMix.",
        "Audio turns an input's sound on or off. M sends it to Master, which is what the stream gets. Both must be green. The same buttons are under each input in the Switcher tab." to "زر الصوت يشغّل صوت المدخل أو يوقفه. وزر M يرسله إلى Master وهو ما يصل إلى البث. يجب أن يكون الاثنان باللون الأخضر. نفس الأزرار تحت كل مدخل في تبويب المشاهد.",
        "\"Listen on the phone\" plays what vMix plays on the PC (the picture helper must be running). Use headphones near the microphones." to "\"استمع من الموبايل\" يشغّل ما يشغّله vMix على الكمبيوتر (يجب أن تكون أداة الصور شغالة). استخدم سماعة رأس قرب الميكروفونات.",
        "\"no audio\" under a camera? In vMix open the input's settings and tick \"Audio Enabled\", then choose its Audio Input." to "\"بلا صوت\" تحت كاميرا؟ في vMix افتح إعدادات المدخل وعلّم على \"Audio Enabled\" ثم اختر Audio Input.",
        "A warning appears at the top when Master has no sound." to "يظهر تحذير في الأعلى عندما لا يوجد صوت في Master.")),
    Step("Program on a screen (Screens tab)" to "البرنامج على شاشة (تبويب الشاشات)", listOf(
        "The tab lists the vMix PC's screens (the picture helper must be running)." to "التبويب يعرض شاشات كمبيوتر vMix (يجب أن تكون أداة الصور شغالة).",
        "\"Show Program\" next to a screen: vMix's Fullscreen output fills that screen and stays on top of every window." to "\"اعرض البرنامج\" بجانب شاشة: شاشة vMix الكاملة تملأ تلك الشاشة وتبقى فوق كل النوافذ.",
        "Hide turns it off." to "\"أخفِ\" يوقفها.")),
    Step("Start and end the stream (Stream tab)" to "بدء وإنهاء البث (تبويب البث)", listOf(
        "Uses the stream settings already saved in vMix." to "يستخدم إعدادات البث المحفوظة في vMix.",
        "New stream key? Press \"Stream key\", paste the key (and the server if it changed), Save. It goes to vMix's first stream destination." to "مفتاح بث جديد؟ اضغط \"مفتاح البث\"، والصق المفتاح (والسيرفر لو تغيّر)، ثم حفظ. يُحفظ في أول وجهة بث في vMix.",
        "The app asks \"Are you sure?\" before starting or ending." to "التطبيق يسأل \"هل أنت متأكد؟\" قبل البدء أو الإنهاء.")),
    Step("If something is wrong" to "لو حدثت مشكلة", listOf(
        "vMix not found: same Wi-Fi? vMix open? Allowed through the Windows firewall?" to "لم يُعثر على vMix: نفس الواي فاي؟ vMix مفتوح؟ مسموح له في الجدار الناري لويندوز؟",
        "\"No picture\": start the vMix picture helper on the vMix PC (step 3)." to "\"لا توجد صورة\": شغّل أداة صور vMix على كمبيوتر vMix (الخطوة 3).",
        "Helper running but still no picture? Its window shows a test address: open it in the phone's browser. If it does not open, close the helper, start it again and press Yes for the firewall." to "الأداة شغالة ولا توجد صورة؟ نافذتها تعرض عنوان اختبار: افتحه في متصفح الموبايل. لو لم يفتح، أغلق الأداة وشغّلها مرة أخرى واضغط Yes للجدار الناري.",
        "Updates: About tab > Check for updates." to "التحديثات: تبويب حول > ابحث عن تحديثات.")),
)

@Composable
fun ColumnScope.HelpPage(lang: String, kind: String = "obs") {
    var which by rememberSaveable { mutableStateOf(kind) }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(p("help", lang), color = TEXT, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        // one guide for OBS, one for vMix
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD).padding(4.dp)) {
            for ((k, label) in listOf("obs" to "OBS", "vmix" to "vMix")) {
                val on = which == k
                Text(label, color = if (on) BG else TEXT, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .background(if (on) GREEN else Color.Transparent).clickable { which = k }.padding(vertical = 8.dp))
            }
        }
        (if (which == "vmix") VMIX_STEPS else STEPS).forEachIndexed { i, s ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = BG, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        modifier = Modifier.size(28.dp).clip(CircleShape).background(GREEN).padding(top = 3.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (lang == "ar") s.title.second else s.title.first, color = TEXT,
                        fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                for ((en, ar) in s.lines) Text("•  " + (if (lang == "ar") ar else en), color = DIM, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.size(8.dp))
    }
}

/** Full page with a Back button, used from the first (connect) screen. */
@Composable
fun ColumnScope.PageWithBack(lang: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Text("‹  " + p("back", lang), color = GREEN, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onBack() }.padding(10.dp))
    }
    content()
}


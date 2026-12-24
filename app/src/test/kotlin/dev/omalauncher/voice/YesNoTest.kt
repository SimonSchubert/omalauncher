package dev.omalauncher.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YesNoTest {
    private fun yes(s: String) = YesNo.YES.containsMatchIn(s)

    private fun no(s: String) = YesNo.NO.matches(s)

    private fun always(s: String) = YesNo.ALWAYS.containsMatchIn(s)

    @Test
    fun yesInEachLanguage() {
        for (s in listOf("Yes.", "okay go ahead", "ja, klar", "sí", "Sim", "ya boleh", "iya", "是的", "好", "可以。", "嗯，行", "對", "對，沒問題", "允許", "Да, давай", "так", "Так.", "добре", "はい", "うん、いいよ", "Oui.", "ouais vas-y", "d'accord", "D’accord.", "Evet.", "tamam, devam et", "olur", "izin ver", "Sì.", "sì, procedi", "va bene", "d’accordo, fallo", "certo", "Có.", "được", "Vâng, làm đi", "ừ", "Đồng ý.", "cho phép", "نعم", "نعم.", "أيوه", "ايوة", "موافق", "تمام، تفضل", "حسنا", "حسنًا", "طيب", "أكيد", "بالتاكيد", "طبعاً", "اسمح", "أجل", "اوكي", "افعل ذلك", "لا بأس", "استمر", "بله", "بله.", "آره", "اره", "باشه", "حتما", "حتماً", "اوکی", "اوكي", "قبوله", "موافقم", "موافق", "تایید می‌کنم", "تأیید ميكنم", "اجازه", "اجازه بده", "اجازه می دم", "انجامش بده", "ادامه بده", "برو", "بله، انجام بده", "باشه، اجرا کن", "اشکالی نداره", "مشکلی نیست", "تمام", "네.", "네, 해 주세요", "응", "좋아요", "그래", "알겠습니다", "허용", "진행해 줘", "Tak.", "tak, zrób to", "dobrze", "jasne", "Pewnie!", "zgoda", "oczywiście", "zezwól", "w porządku, kontynuuj", "śmiało", "Śmiało", "ใช่", "ใช่ครับ", "ได้เลยค่ะ", "โอเค", "ตกลง ทำเลย", "อนุญาต", "ครับ", "ไม่มีปัญหา", "Ano.", "ano, udělej to", "ano udělej to", "jo", "Jasně!", "tak jo", "dobře", "povolit", "v pořádku, pokračuj", "Žádný problém", "do toho", "Igen.", "igen, csináld", "igen csináld meg", "Persze!", "jó", "Rendben.", "oké, mehet", "engedélyezés", "engedélyezem", "nem probléma", "Úgy van", "hajrá", "Da.", "da, te rog", "Sigur că da.", "sigur", "Bine.", "în regulă", "În regulă.", "de acord", "permite", "nicio problemă", "dă-i drumul", "Ja.", "ja, graag", "Jazeker!", "zeker", "Natuurlijk.", "oké, ga je gang", "prima", "is goed", "akkoord", "toestaan", "doe maar", "geen probleem", "ja hoor", "Ja.", "japp", "Visst!", "okej", "kör på", "tillåt", "Självklart, inga problem")) assertTrue(s, yes(s))
    }

    @Test
    fun notYes() {
        for (s in listOf("yesterday's file instead", "goal is different", "simpan ke folder lain", "不好", "不是这个", "别删", "別刪", "對不起，不要", "不允許", "nope", "Так, сделай по-другому", "такой не нужен", "ouvre plutôt l’autre dossier", "tamamen başka bir şey yap", "yarın tekrar sor", "sistema l’altro file", "certificato sbagliato", "có thể dùng thư mục khác không", "được không, hay thử cách khác", "نعمل على الملف الآخر", "أجل المهمة إلى الغد", "ممكن تستخدم مجلدا آخر", "تابع الملف الآخر", "افعل شيئا آخر", "تماما كما في الملف السابق", "أي ملف تقصد", "لا", "تمام فایل‌ها را پاک کن", "تمام پوشه را نشانم بده", "موافق نیستم", "اجازه نده", "قبول نمی‌کنم", "تایید نکن", "انجام نده", "ادامه نده", "البته که نه", "برو به پوشه دیگر", "درست نیست", "درست کن آن فایل را", "خوب نیست", "نه", "네 파일 말고 다른 거", "어디에 저장했어?", "허용하지 마", "좋아하는 폴더로 옮겨 줘", "괜찮아요", "tak samo jak w poprzednim pliku", "dobrze by było użyć innego folderu", "pewnie nie ten plik", "nie zezwalaj", "nie", "zrób najpierw kopię", "kontynuuj w innym folderze", "ไม่", "ไม่ได้", "ไม่อนุญาต", "ได้ไหม", "ใช่ไหม", "ทำอย่างอื่นแทน", "ได้ยินไหม", "ดีกว่าถ้าใช้โฟลเดอร์อื่น", "ne", "dobře by bylo použít jinou složku", "určitě ne", "udělej to jinak", "klidně použij jinou složku", "nepovolovat", "jasně že ne", "anonymní soubor", "nem", "persze, hogy nem", "persze hogy nem", "jó lenne egy másik mappa", "biztosan nem", "csináld máshogy", "ne engedélyezd", "igenis más fájl", "folytasd egy másik mappában", "dar folosește alt dosar", "bine ai venit", "fă asta în alt dosar", "sigur că nu", "bineînțeles că nu", "datele din alt dosar", "goed idee, maar later", "doe het in een andere map", "zeker niet", "natuurlijk niet", "start de andere app", "graag een andere map", "nee", "visst inte", "kör inte det", "bra men byt namn", "ja men inte den mappen", "tillåt inte", "gör det inte")) assertFalse(s, yes(s))
    }

    @Test
    fun yesWithMoreYesOrThanks() {
        for (s in listOf("yes please", "Yes, please do it.", "yeah go for it", "sure, no problem", "okay thanks", "ja bitte", "ja, mach das", "sí, hazlo por favor", "oui, allez-y", "sim, pode fazer", "да, пожалуйста", "好的，谢谢", "はい、お願いします", "tak, proszę", "ano, prosím", "ja, dank je", "ja tack", "Ja, gör det.", "okej, kör på", "visst, det går bra, tack")) assertTrue(s, yes(s))
    }

    @Test
    fun yesThatGoesOnToSomethingElseApprovesNothing() {
        for (s in listOf("OK stop", "okay, no, don't do that", "ok wait", "sure, but don't delete the backup", "go back", "yes but not that folder", "fine, cancel it", "allow nothing", "do it differently", "go to the other folder instead", "yeah no", "ja nein, lieber nicht", "ja, aber nicht löschen", "klar ist das falsch", "oui mais non", "vale, no lo hagas", "да нет", "好，但是不要删除", "はい、でも消さないで", "네, 하지만 삭제하지 마", "tak, ale nie usuwaj", "ano, ale nemaž to", "igen, de ne töröld", "da, dar nu șterge", "prima, maar niet doen", "oké, stop", "نعم، لكن لا تحذف", "بله، ولی پاک نکن", "thanks", "danke", "please", "ja, men radera inte filen", "okej, gör det inte", "visst, fast i en annan mapp", "kör men inte som root")) {
            assertFalse(s, yes(s))
            assertFalse(s, always(s))
        }
    }

    @Test
    fun noInEachLanguage() {
        for (s in listOf("No.", "nein", "não", "nao!", "tidak", "jangan", "不", "不要", "别。", "別。", "算了", "取消", "拒絕", "Нет.", "не надо", "ні", "いいえ", "だめ", "Non.", "non merci", "laisse tomber", "Hayır.", "iptal", "İptal.", "boş ver", "gerek yok", "No grazie.", "annulla", "lascia perdere", "Không.", "không cần", "thôi", "Hủy", "đừng", "لا", "لا.", "لأ", "كلا", "لا، شكرا", "لا شكرًا", "إلغاء", "الغاء", "ألغ", "الغي", "توقف", "لا تفعل", "لا أريد", "لا داعي", "انس الأمر", "انسى الامر", "نه", "نه.", "نه، ممنون", "نه ممنون", "نخیر", "لغو", "لغو کن", "کنسل", "كنسل كن", "متوقف کن", "توقف", "بسه", "نکن", "انجام نده", "اجازه نده", "نمی‌خوام", "نمی خوام", "نمیخوام", "نمي‌خواهم", "موافق نیستم", "رد کن", "بی‌خیال", "بیخیال", "بی خیال شو", "ولش کن", "مهم نیست", "ایست", "بایست", "هرگز", "اصلا", "아니요.", "아뇨", "아니요, 괜찮아요", "취소", "하지 마", "됐어요", "안 돼", "Nie.", "nie, dziękuję", "nie dzięki", "anuluj", "nie rób tego", "przestań", "daj spokój", "nie zezwalaj", "nie ma mowy", "ไม่", "ไม่ครับ", "ไม่ใช่ค่ะ", "ไม่ต้อง", "ไม่เป็นไร ขอบคุณครับ", "ไม่อนุญาต", "อย่าทำ", "ยกเลิก", "หยุดก่อน", "ปฏิเสธ", "Ne.", "ne, děkuji", "ne díky", "zrušit", "zamítnout", "nedělej to", "přestaň", "nech to být", "v žádném případě", "určitě ne", "Nem.", "nem, köszönöm", "nem kösz", "köszönöm, nem", "ne", "mégse", "elutasítás", "ne csináld", "hagyd abba", "Állj!", "persze, hogy nem", "szó sem lehet róla", "inkább ne", "Nu.", "nu, mulțumesc", "nu mulțumesc", "Anulează.", "oprește", "las-o baltă", "În niciun caz.", "sigur că nu", "refuz", "nu e nevoie", "Nee.", "nee, dank je", "nee bedankt", "Annuleren.", "niet doen", "laat maar", "Geen sprake van.", "natuurlijk niet", "sta het niet toe", "liever niet", "hoeft niet", "Nej.", "nej tack", "avbryt", "låt bli", "gör det inte", "strunta i det", "absolut inte")) assertTrue(s, no(s))
    }

    @Test
    fun anythingMoreIsWhatToDoInstead() {
        for (s in listOf("no, use the other folder", "不要删除，改一下名字", "取消釘選就好", "tidak, pakai yang lain", "nein danke, mach es anders", "non, utilise l’autre dossier", "hayır, diğer klasörü kullan", "no, usa l’altra cartella", "không, dùng thư mục khác", "لا، استخدم المجلد الآخر", "لا تفعل ذلك في هذا المجلد", "إلغاء التثبيت فقط", "لا بأس", "نه، از پوشه دیگر استفاده کن", "لغو نصب فقط", "نکن این کار را در این پوشه", "نه همیشه", "اشکالی نداره", "아니, 다른 폴더를 써 줘", "nie, użyj innego folderu", "nie usuwaj, tylko zmień nazwę", "nie zawsze", "ไม่ ใช้โฟลเดอร์อื่น", "อย่าลบ แค่เปลี่ยนชื่อ", "ไม่ทุกครั้ง", "ไม่มีปัญหา", "ne, použij jinou složku", "nemaž to, jen to přejmenuj", "ne vždy", "nem, használj másik mappát", "ne töröld, csak nevezd át", "nem mindig", "nem probléma", "nu, folosește celălalt dosar", "nu șterge, doar redenumește", "nu întotdeauna", "nee, gebruik de andere map", "niet verwijderen, alleen hernoemen", "niet altijd", "nej, använd den andra mappen", "avbryt nedladdningen i stället")) assertFalse(s, no(s))
    }

    @Test
    fun alwaysAlone() {
        for (s in listOf("always", "Always.", "yes, always", "Ja, immer.", "always allow", "allow always", "siempre", "всегда", "Так, завжди", "总是允许", "總是允許", "一律允許", "始終允許", "好，永遠允許", "いつも", "oui, toujours", "toujours autoriser", "evet, her zaman", "Her zaman izin ver.", "daima", "sì, sempre", "Sempre.", "consenti sempre", "luôn luôn", "Có, luôn cho phép.", "cho phép luôn", "دائما", "دائماً.", "دايما", "نعم، دائما", "اسمح دائما", "السماح دائمًا", "دائما اسمح", "موافق، اسمح به دائما", "في كل مرة", "همیشه", "همیشه.", "هميشه", "بله، همیشه", "آره همیشه", "همیشه اجازه بده", "اجازه بده همیشه", "همیشه مجاز", "برای همیشه", "باشه، همیشه اجازه می‌دم", "هر بار", "دایما", "항상", "네, 항상 허용", "항상 허용해 줘", "언제나", "zawsze", "Zawsze.", "tak, zawsze", "zawsze zezwalaj", "zezwalaj zawsze", "dobrze, zawsze zezwól", "za każdym razem", "ทุกครั้ง", "อนุญาตทุกครั้ง", "ใช่ ทุกครั้ง", "ได้ครับ อนุญาตตลอด", "เสมอ", "ทุกครั้งเลยครับ", "vždy", "Vždy.", "ano, vždy", "vždy povolit", "povolit vždy", "jo, vždycky povol", "pokaždé", "mindig", "Mindig.", "igen, mindig", "mindig engedélyezd", "engedélyezés mindig", "jó, mindig engedélyezze", "minden alkalommal", "Întotdeauna.", "da, întotdeauna", "permite întotdeauna", "mereu", "de fiecare dată", "altijd", "Altijd.", "ja, altijd", "altijd toestaan", "sta altijd toe", "oké, altijd toestaan", "elke keer", "alltid", "Ja, alltid.", "tillåt alltid", "alltid tillåt", "okej, varje gång")) {
            assertTrue(s, always(s))
        }
    }

    @Test
    fun alwaysInASentenceIsWhatToDoInstead() {
        for (s in listOf("always ask me first", "一律先問我", "no, not always", "immer im anderen ordner", "toujours me demander", "her zaman önce bana sor", "sempre nella cartella home", "luôn hỏi tôi trước", "دائما اسألني أولا", "لا، ليس دائما", "دائما في المجلد الآخر", "همیشه اول از من بپرس", "نه، نه همیشه", "همیشه در پوشه دیگر", "بله", "نعم", "yes", "항상 먼저 물어봐", "계속", "zawsze najpierw pytaj", "nie, nie zawsze", "zawsze w innym folderze", "tak", "ถามฉันก่อนทุกครั้ง", "ไม่ทุกครั้ง", "ทุกครั้งให้ถามก่อน", "ใช่", "vždy se nejdřív zeptej", "ne, ne vždy", "vždy v jiné složce", "ano", "mindig kérdezz meg előbb", "nem, nem mindig", "mindig egy másik mappában", "igen", "întotdeauna întreabă-mă mai întâi", "nu, nu întotdeauna", "întotdeauna în alt dosar", "da", "altijd eerst aan mij vragen", "nee, niet altijd", "altijd in een andere map", "ja", "fråga mig alltid först", "alltid i den andra mappen")) assertFalse(s, always(s))
    }
}

package dev.omalauncher.voice

internal object YesNo {
    /*
     * Yes and no to a question, in the screen's languages, as speech-to-text writes them. Not \W or \b: Android's
     * ICU counts CJK as word characters and the JVM doesn't, and Chinese has no word breaks to find anyway.
     */
    private const val EDGE = "[\\s\\p{P}]*"

    /** How an Arabic word in -an ends, as speech-to-text writes it: a bare alef, or with the tanween before or after it. */
    private const val AN = "(?:ا\\u064B?|\\u064Bا)"

    /** Persian ی and ک, or the Arabic letters speech-to-text may write for them. */
    private const val Y = "[یي]"
    private const val K = "[کك]"

    /** Inside a Persian compound (نمی‌خوام): a half-space, a space or nothing. */
    private const val ZW = "[\\u200C ]?"

    /** تأیید as it's spelled: تأیید, تایید, تائید. */
    private const val TAYID = "ت[أا][یيئ]${Y}د"

    /**
     * After an Arabic yes that is also the first word of Persian sentences: not when a Persian sentence goes on,
     * told by a letter only Persian has before any punctuation ("تمام فایل‌ها…" is all files, "موافق نیستم" I don't agree).
     */
    private const val NOT_PERSIAN = "(?!\\s+[^\\p{P}]*[پچژگکی\\u200C])"

    private const val THAI_POLITE = "(?:\\s*(?:ครับผม|ครับ|คับ|ค่ะ|คะ|จ้ะ|จ้า|นะ|เลย|สิ))*"
    private const val THAI_OK = "(?:ใช่|ได้|โอเค|ตกลง)$THAI_POLITE"

    private const val CZECH_YES =
        "(?:ano|jo|jasně|jasně že ano|jasně že jo|tak jo|dobře|dobrá|fajn|určitě|jistě|samozřejmě|rozhodně|rozhodně ano|klidně|platí|" +
            "souhlasím|povolit|povol|povolte|povoluji|povoluju|můžeš|můžete|může být|v pořádku|není problém|žádný problém|Žádný problém|" +
            "udělej to|udělejte to|proveď to|proveďte to|spusť to|spusťte to|pokračuj|pokračujte|do toho)"

    private const val SLOVAK_YES =
        "(?:áno|Áno|áno áno|Áno áno|jasné|jasné že áno|jasne|dobre|dobre teda|fajn|určite|určite áno|iste|samozrejme|samozrejme že áno|rozhodne|rozhodne áno|pokojne|platí|" +
            "súhlasím|povoliť|povoľ|povoľte|povoľ to|povoľte to|povoľujem|môžeš|môžete|môže byť|v poriadku|nie je problém|žiadny problém|Žiadny problém|" +
            "urob to|urobte to|sprav to|spravte to|vykonaj to|vykonajte to|spusti to|spustite to|pokračuj|pokračujte|do toho|poďme na to)"

    private const val CATALAN_YES =
        "(?:sí|sí sí|i tant|i tant que sí|és clar|És clar|és clar que sí|És clar que sí|esclar|esclar que sí|clar|clar que sí|d'acord|d’acord|hi estic d'acord|hi estic d’acord|" +
            "molt bé|està bé|em sembla bé|perfecte|correcte|segur|per descomptat|naturalment|cap problema|no hi ha cap problema|no hi ha problema|" +
            "permet|permet-ho|ho permeto|t'ho permeto|t’ho permeto|autoritza|autoritza-ho|ho autoritzo|aprova|aprova-ho|ho aprovo|accepta|accepto|" +
            "pots|pots fer-ho|fes-ho|fes ho|executa-ho|executa ho|endavant|tira endavant|continua|som-hi|som hi)"

    private const val CROATIAN_YES =
        "(?:da|da da|da naravno|naravno|naravno da|svakako|dakako|može|može se|može tako|u redu|u redu je|sve u redu|dobro|dobro je|jasno|sigurno|apsolutno|važi|vrijedi|okej|ok|" +
            "slažem se|slobodno|samo naprijed|naprijed|nema problema|nema frke|nije problem|dopusti|dopustite|dopusti to|dopustite to|dopuštam|dopušteno|" +
            "dozvoli|dozvolite|dozvoljavam|odobri|odobrite|odobravam|odobreno|učini to|učinite to|napravi to|napravite to|pokreni|pokrenite|pokreni to|pokrenite to|" +
            "izvrši to|izvršite to|nastavi|nastavite|samo nastavi|samo nastavite|kreni|krenite|ajde|hajde|možeš|možete|točno)"

    private const val BULGARIAN_YES =
        "(?:да|да да|да,? разбира се|разбира се(?!,? че не)|добре|много добре|може|може да|става|ок|окей|хубаво|чудесно|супер|точно така|ясно|естествено|със сигурност|непременно|абсолютно|" +
            "съгласен съм|съгласна съм|съгласен|съгласна|няма проблем|няма проблеми|нямам нищо против|разреши|разрешете|разреши го|разрешавам|разрешено|разрешено е|" +
            "позволи|позволете|позволявам|позволено|одобрявам|одобрено|одобри|одобрете|направи го|направете го|изпълни го|изпълнете го|пусни го|пуснете го|" +
            "продължи|продължете|продължавай|продължавайте|давай|давайте|действай|действайте|хайде|можеш|можете)"

    private const val SLOVENIAN_YES =
        "(?:ja|ja ja|ja,? seveda|seveda(?!,? da ne)|seveda da|lahko|kar lahko|v redu|v redu je|vse v redu|prav|kar prav|dobro|zelo dobro|okej|ok|velja|drži|jasno|gotovo|vsekakor|absolutno|zagotovo|" +
            "super|odlično|točno|točno tako|tako je|strinjam se|se strinjam|ni problema|brez problema|brez skrbi|dovoli|dovolite|dovoli to|dovolite to|dovolim|dovoljujem|dovoljeno|" +
            "odobri|odobrite|odobravam|odobreno|potrjujem|potrdi|potrdite|naredi to|naredite to|stori to|storite to|izvedi|izvedite|izvedi to|izvedite to|zaženi|zaženite|zaženi to|zaženite to|" +
            "nadaljuj|nadaljujte|kar nadaljuj|kar nadaljujte|kar|kar daj|kar dajte|daj|dajte|dajmo|kar naprej|kar izvoli|izvoli|izvolite)"

    private const val HUNGARIAN_YES =
        "(?:igen|persze(?!,? hogy n)|hát persze(?!,? hogy n)|jó|jól van|jó lesz|rendben|rendben van|oké|okés|oksa|naná|hogyne|természetesen|biztosan|nyugodtan|" +
            "egyetértek|engedélyezés|engedélyezem|engedélyezd|engedélyezze|engedem|megengedem|mehet|csináld|csinálja|csináld meg|csinálja meg|" +
            "tedd meg|tegye meg|futtasd|futtassa|indítsd|indítsa|indítsd el|indítsa el|folytasd|folytassa|folytathatod|folytathatja|hajrá|rajta|" +
            "nem probléma|nem gond|semmi gond|semmi probléma|úgy van|Úgy van)"

    private const val ROMANIAN_YES =
        "(?:da|sigur|sigur că da|desigur|firește|bineînțeles|bine|foarte bine|în regulă|În regulă|e în regulă|e ok|de acord|sunt de acord|perfect|" +
            "permite|permit|aprob|aprobă|accept|acceptă|confirm|poți|se poate|fă asta|fă-o|fă așa|rulează|rulează-o|pornește|pornește-o|" +
            "continuă|mergi mai departe|dă-i drumul|dă-i bătaie|hai|haide|nicio problemă|nu e nicio problemă|cum să nu)"

    private const val DUTCH_YES =
        "(?:ja|jazeker|ja hoor|ja graag|ja zeker|zeker|zeker weten|natuurlijk|tuurlijk|oké|okee|prima|goed|is goed|dat is goed|het is goed|helemaal goed|" +
            "in orde|akkoord|klopt|absoluut|graag|top|mag|dat mag|geen probleem|geen punt|ga je gang|ga door|ga verder|ga maar|doe maar|doe het|doe het maar|" +
            "doe dat maar|doen|voer uit|voer het uit|uitvoeren|toestaan|sta toe|sta het toe|ik sta het toe|goedkeuren|keur goed|ik keur het goed|vooruit|kom maar op)"

    private const val SWEDISH_YES =
        "(?:ja|japp|jajamän|jadå|jodå|ja då|jo då|javisst|ja visst|visst|absolut|självklart|såklart|naturligtvis|givetvis|okej|bra|det är bra|det blir bra|det går bra|" +
            "går bra|gärna|ja gärna|perfekt|toppen|visst får du det|det får du|inga problem|inget problem|kör|kör på|kör det|kör igång|gör det|gör så|" +
            "tillåt|tillåt det|jag tillåter det|tillåtet|godkänn|godkänn det|godkänt|jag godkänner|jag godkänner det|fortsätt|gå vidare|varsågod|stämmer|det stämmer)"

    private fun accentsOptional(greek: String) =
        greek.replace(Regex("[άέήίόύώ]")) { "[${it.value}${"αεηιουω"["άέήίόύώ".indexOf(it.value)]}]" }

    private const val DANISH_YES =
        "(?:ja|jep|jeps|jo|jada|ja da|jo da|jovist|ja selvfølgelig|selvfølgelig|naturligvis|absolut|bestemt|helt sikkert|klart|okay|ok|fint|det er fint|fint nok|" +
            "det er i orden|i orden|det er okay|gerne|ja gerne|meget gerne|perfekt|super|det må du gerne|det må du godt|du må gerne|intet problem|ikke noget problem|" +
            "kør|kør bare|kør det|kør løs|gør det|gør det bare|bare gør det|tillad|tillad det|jeg tillader det|tilladt|godkend|godkend det|godkendt|jeg godkender|jeg godkender det|" +
            "fortsæt|fortsæt bare|gå videre|kom i gang|værsgo|det stemmer|præcis|lige præcis)"

    private const val FINNISH_YES =
        "(?:kyllä|kyllä vain|kyllä käy|joo|joo joo|juu|jep|jees|okei|ok|selvä|selvä juttu|hyvä|hyvä on|hyvin|toki|totta kai|tottakai|tietysti|tietenkin|ilman muuta|ehdottomasti|varmasti|" +
            "sopii|se sopii|käy|se käy|käy hyvin|mielellään|täydellistä|ei ongelmaa|ei ongelmia|tee se|tee niin|tee vain|anna mennä|anna palaa|siitä vain|aja se|suorita|suorita se|" +
            "salli|salli se|sallin|sallin sen|sallittu|hyväksy|hyväksy se|hyväksyn|hyväksyn sen|hyväksytty|jatka|jatka vain|ole hyvä|saat tehdä sen|voit tehdä sen|pitää paikkansa|juuri niin)"

    private const val NORWEGIAN_YES =
        "(?:ja|japp|jepp|jo|joda|jada|ja da|jo da|javisst|ja visst|ja gjerne|gjerne|veldig gjerne|selvfølgelig|ja selvfølgelig|selvsagt|naturligvis|absolutt|klart|klart det|sikkert|helt sikkert|" +
            "okei|ok|greit|det er greit|helt greit|greit nok|fint|det er fint|bra|det er bra|i orden|det er i orden|den er grei|perfekt|supert|topp|det kan du|det får du lov til|du kan gjerne det|" +
            "ikke noe problem|ingen problem|null problem|kjør|kjør på|bare kjør|bare kjør på|kjør i vei|kjør det|gjør det|bare gjør det|gjør det bare|tillat|tillat det|jeg tillater det|tillatt|" +
            "godkjenn|godkjenn det|godkjent|jeg godkjenner|jeg godkjenner det|fortsett|bare fortsett|gå videre|sett i gang|vær så god|værsågod|det stemmer|stemmer|nettopp|akkurat)"

    private val GREEK_YES =
        accentsOptional(
            "(?:ναι|ναι ναι|ναι αμέ|αμέ|μάλιστα|βέβαια|βεβαίως|ναι βέβαια|φυσικά|ναι φυσικά|σίγουρα|εννοείται|ασφαλώς|οπωσδήποτε|εντάξει|οκέι|οκ|καλά|καλώς|ωραία|τέλεια|" +
                "μια χαρά|σύμφωνοι|συμφωνώ|σωστά|σωστό|ακριβώς|έγινε|κανένα πρόβλημα|δεν υπάρχει πρόβλημα|κάν'το|κάν’το|κάν' το|κάν’ το|κάνε το|κάντο|κάνε έτσι|" +
                "προχώρα|προχώρησε|συνέχισε|συνέχισέ το|εκτέλεσέ το|τρέξ'το|τρέξ’το|τρέξ' το|τρέξ’ το|τρέξε το|ξεκίνα|επιτρέπεται|να επιτρέπεται|το επιτρέπω|επιτρέπω|επίτρεψέ το|" +
                "επίτρεψε|επίτρεψε το|εγκρίνω|το εγκρίνω|ενέκρινέ το|μπορείς|άντε|πάμε)",
        )

    private val GREEK_NO =
        accentsOptional(
            "όχι|όχι όχι|μπα|όχι$EDGE(?:ευχαριστώ|σε ευχαριστώ)|ευχαριστώ$EDGE(?:όχι)|όχι τώρα|όχι βέβαια|φυσικά όχι|φυσικά και όχι|βέβαια όχι|σίγουρα όχι|καλύτερα όχι|" +
                "σε καμία περίπτωση|με τίποτα|ούτε να το σκέφτεσαι|αποκλείεται|ποτέ|μην το κάνεις|μην το κάνεις αυτό|μη|μην το εκτελέσεις|μην το τρέξεις|μην το επιτρέψεις|" +
                "δεν το επιτρέπω|δεν επιτρέπω|δεν επιτρέπεται|να μην επιτρέπεται|δεν το εγκρίνω|δεν εγκρίνω|δεν συμφωνώ|δε συμφωνώ|δεν θέλω|δε θέλω|δεν το θέλω|δε χρειάζεται|δεν χρειάζεται|" +
                "απόρριψη|απορρίπτεται|απόρριψέ το|το απορρίπτω|ακύρωση|ακύρωσε|ακύρωσέ το|άκυρο|σταμάτα|σταμάτησε|σταμάτα το|στοπ|διακοπή|άσ'το|άσ’το|άσ' το|άσ’ το|άστο|άσε το|άσε|" +
                "ξέχνα το|ξέχασέ το|ξέχνατο|παράτα το|δεν πειράζει",
        )

    private val GREEK_ALLOW =
        accentsOptional("(?:να επιτρέπεται|επιτρέπεται|να το επιτρέπεις|επίτρεψέ το|επίτρεψε το|επίτρεψε|επέτρεπέ το|το επιτρέπω|επιτρέπω|εγκρίνω)")

    private val GREEK_ALWAYS = accentsOptional("(?:πάντα|πάντοτε|για πάντα|κάθε φορά)")

    private const val POLITE =
        "(?:please|thanks|thank you|bitte|danke|por favor|gracias|s'il te plaît|s'il vous plaît|s’il te plaît|s’il vous plaît|merci|obrigado|obrigada|" +
            "tolong|terima kasih|пожалуйста|спасибо|будь ласка|дякую|lütfen|teşekkürler|per favore|grazie|cảm ơn|من فضلك|لو سمحت|شكر$AN|لطفا|ممنون|" +
            "proszę|dziękuję|dzięki|prosím|děkuji|díky|ďakujem|Ďakujem|vďaka|si us plau|sisplau|gràcies|moltes gràcies|hvala|hvala lijepa|hvala ti|hvala vam|hvala lepa|najlepša hvala|lepa hvala|prosim|prosim lepo|molim|molim te|molim vas|моля|моля те|моля ви|благодаря|благодаря ти|благодаря ви|мерси|kérlek|kérem|köszönöm|köszi|te rog|vă rog|mulțumesc|mersi|alsjeblieft|alstublieft|dank je|dank u|bedankt|tack|tack så mycket|snälla|tak|mange tak|tusind tak|kiitos|kiitti|kiitoksia|ole kiltti|takk|takk skal du ha|tusen takk|mange takk|vær så snill|er du snill|" +
            "ευχαριστώ|σε ευχαριστώ|ευχαριστω|σε ευχαριστω|παρακαλώ|σε παρακαλώ|παρακαλω|σε παρακαλω|" +
            "谢谢|謝謝|请|請)(?![\\p{L}\\p{N}])"

    internal val YES =
        Regex(
            "^$EDGE(?:(?:(?:yes|yeah|yep|yup|sure|ok|okay|allow|allowed|allow it|approve|approved|approve it|go ahead|do it|do that|run it|go|go for it|go on|" +
                "fine|that's fine|that’s fine|alright|all right|please do|of course|absolutely|definitely|certainly|sounds good|perfect|great|proceed|continue|" +
                "you can|you may|no problem|" +
                "mach das|mach es|mach|mach mal|mach ruhig|gerne|gern|natürlich|sicher|genau|passt|in ordnung|einverstanden|erlauben|erlaubt|kein problem|nur zu|" +
                "hazlo|adelante|por supuesto|de acuerdo|está bien|permitir|permítelo|sin problema|dale|" +
                "allez-y|fais-le|faites-le|autoriser|autorise|pas de problème|c'est bon|c’est bon|parfait|" +
                "claro que sim|pode fazer|faça isso|faz isso|está bem|tudo bem|permitir|sem problema|com certeza|" +
                "silakan|lanjutkan|lakukan|tentu|tentu saja|izinkan|baik|setuju|" +
                "разреши|разрешаю|делай|сделай|продолжай|согласен|согласна|да да|без проблем|" +
                "так, звісно|дозволяю|роби|зроби|продовжуй|згоден|згодна|" +
                "yap|sorun değil|izin veriyorum|certo che sì|d'accordissimo|perfetto|fai pure|nessun problema|" +
                "ja|klar|si|sí|vale|claro|oui|ouais|d'accord|d’accord|vas-y|vas y|bien sûr|sim|pode|ya|iya|boleh|oke|да|конечно|давай|хорошо|ладно|можно|" +
                "звісно|гаразд|добре|можна|evet|tamam|tamamdır|olur|tabii|tabi|elbette|onayla|onaylıyorum|izin ver|devam et|sì|certo|certamente|va bene|d'accordo|d’accordo|vai pure|procedi|fallo|consenti|autorizza|" +
                // Vietnamese; capitals listed where speech-to-text may start with one (no UNICODE_CASE).
                "vâng|ừ|Ừ|ừm|Ừm|dạ được|đồng ý|Đồng ý|cho phép|làm đi|tiếp tục|được rồi|Được rồi|chắc chắn rồi)(?![\\p{L}\\p{N}])" +
                // Vietnamese yes, but only alone: "có thể…" (can …) and "được…" start other sentences.
                "|(?:có|Có|được|Được|dạ|Dạ)(?=$EDGE$)" +
                // Arabic, with the spellings speech-to-text gives a hamza (أ ا إ). The letter check after it keeps
                // "نعمل…" (we work …) and "تماما…" from counting as نعم and تمام.
                "|(?:نعم|[أاإ]يو[هةا]|موافق$NOT_PERSIAN|[أا]وافق|تمام$NOT_PERSIAN|حسن$AN|طيب|ماشي|[أا]كيد|بالت[أا]كيد|طبع$AN|بالطبع|تفضل|[أاإ]سمح|سماح|السماح|مسموح|" +
                "[أا]وكي|[أا]وكيه|[أا]وك|[اإ]فعلها|[اإ]فعل ذلك|[اإ]فعل هذا|نفذ ذلك|نفذه|نفذها|لا ب[أا]س|لا مانع|لا مشكل[ةه])(?![\\p{L}\\p{N}])" +
                // Arabic yes, but only alone: "أجل المهمة" (postpone the task), "ممكن…" (could you …), "تابع…" and
                // "افعل…" start other sentences.
                "|(?:[أا]جل|ممكن|جيد|صح|صحيح|تابع|[أا]كمل|كمل|[اإ]ستمر|[اإ]فعل|نفذ|[إاأ]ي|[إا]يه|[آأا]ه|يلا|هيا)(?=$EDGE$)" +
                // Persian, with ی / ي, ک / ك and the half-space as speech-to-text writes them.
                "|(?:بله|بل$Y|[آا]ره|[آا]ر$Y|باشه|باشد|حتم$AN|او$K$Y|او$K${Y}ه|ا$K$Y|قبوله|قبول دارم|قبول م$Y$ZW${K}نم|موافقم|" +
                "$TAYID م$Y$ZW${K}نم|$TAYID شد|$TAYID${K}ن|$TAYID ${K}ن|اجازه بده|اجازه م$Y${ZW}ده?م|اجازه دادم|مجازه|مجاز است|" +
                "انجام بده|انجامش بده|اجرا ${K}ن|اجراش ${K}ن|ادامه بده|شروع ${K}ن|بزن بر${Y}م|بفرما|بفرما[یيئ]${Y}د|" +
                "درسته|خوبه|عال${Y}ه|حله|مش${K}ل$Y ن${Y}ست|اش${K}ال$Y ندار[هد]|ع${Y}ب$Y ندار[هد]|مانع$Y ندار[هد]|چرا ${K}ه نه)(?![\\p{L}\\p{N}])" +
                // Persian yes, but only alone: the "not" comes after these ("اجازه نده" don't allow, "قبول نمی‌کنم",
                // "تایید نکن"), "البته که نه" is of course not, and "برو به…" (go to …) starts another sentence.
                "|(?:اجازه|مجاز|قبول|$TAYID|البته|انجام|ادامه|اجرا|درست|خوب|عال$Y|برو|ب${K}ن)(?=$EDGE$)" +
                // Ukrainian yes, but only alone: a Russian sentence often starts with it ("so, …").
                "|так(?=$EDGE$)" +
                "|(?:좋아요|좋습니다|그래요|알겠어|알겠어요|알겠습니다|알았어|알았어요|물론이죠|물론입니다|당연하죠|당연하지|오케이|" +
                "진행하세요|진행해 주세요|진행해주세요|진행해 줘|진행해줘|계속하세요|계속해 주세요|계속해 줘|계속해줘|해 주세요|해주세요|해 줘|해줘|" +
                "그렇게 해|그렇게 해 줘|그렇게 해 주세요|허용합니다|허용해 주세요|허용해주세요|허용해 줘|허용해줘|승인합니다)(?![\\p{L}\\p{N}])" +
                "|(?:네|예|응|어|엉|웅|네 네|네네|예 예|좋아|그래|그럼|물론|허용|허용해|승인|확인|진행|계속)(?=\\p{P}|$EDGE$)" +
                "|(?:oczywiście|no jasne|jasne że tak|zgoda|zgadzam się|zezwalam|pozwalam|zrób to|zrób tak|rób to|wykonaj|wykonaj to|w porządku|" +
                "może być|spoko|okej|dawaj|śmiało|Śmiało|działaj|proszę bardzo)(?![\\p{L}\\p{N}])" +
                "|(?:tak|tak tak|dobrze|jasne|pewnie|zezwól|pozwól|kontynuuj|zrób|rób|dalej)(?=\\p{P}|$EDGE$)" +
                "|(?:(?:$THAI_OK|(?:อนุญาต|อนุมัติ|ยืนยัน|เห็นด้วย|แน่นอน|ทำต่อ|ทำ|ไปต่อ|ดำเนินการต่อ|ดำเนินการ|ลุย|จัดไป|เอา|ดี|ไม่มีปัญหา|ครับ|ค่ะ|อืม|อือ|เออ)$THAI_POLITE)$EDGE)+$" +
                "|(?:$CZECH_YES(?:\\s+$CZECH_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$SLOVAK_YES(?:\\s+$SLOVAK_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$CATALAN_YES(?:\\s+$CATALAN_YES)*)(?=\\p{P}|$EDGE$|\\s+$POLITE)" +
                "|(?:$CROATIAN_YES(?:\\s+$CROATIAN_YES)*)(?=\\p{P}|$EDGE$|\\s+$POLITE)" +
                "|(?:$BULGARIAN_YES(?:\\s+$BULGARIAN_YES)*)(?=\\p{P}|$EDGE$|\\s+$POLITE)" +
                "|(?:$SLOVENIAN_YES(?:\\s+$SLOVENIAN_YES)*)(?=\\p{P}|$EDGE$|\\s+$POLITE)" +
                "|(?:$HUNGARIAN_YES(?:\\s+$HUNGARIAN_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$ROMANIAN_YES(?:\\s+$ROMANIAN_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$DUTCH_YES(?:\\s+$DUTCH_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$SWEDISH_YES(?:\\s+$SWEDISH_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$DANISH_YES(?:\\s+$DANISH_YES)*)(?=\\p{P}|$EDGE$)" +
                "|(?:$FINNISH_YES(?:\\s+$FINNISH_YES)*)(?=\\p{P}|$EDGE$|\\s+$POLITE)" +
                "|(?:$NORWEGIAN_YES(?:\\s+$NORWEGIAN_YES)*)(?=\\p{P}|$EDGE$|\\s+$POLITE)" +
                "|(?:$GREEK_YES(?:\\s+$GREEK_YES)*)(?=\\p{P}|$EDGE$)" +
                "|是的|是|好的|好吧|好|可以的|可以|行|对的|对|對的|對(?!不)|允许|允許|同意|当然|當然|没问题|沒問題|继续|繼續|嗯|" +
                "はい|ええ|うん|いいよ|どうぞ|お願いします|お願い|許可します|許可する|許可|やってください|やって|もちろん)$EDGE(?:$POLITE$EDGE)?){1,6}$",
            RegexOption.IGNORE_CASE,
        )
    internal val NO =
        Regex(
            "^$EDGE(?:no|nope|deny|don't|do not|stop|cancel|never mind|nevermind|nein|non|não|nao|tidak|jangan|" +
                "non merci|annule|arrête|laisse tomber|pas question|" +
                // Turkish İ has no lower case match without UNICODE_CASE, so both are listed.
                "no grazie|annulla|lascia perdere|lascia stare|non farlo|fermati|assolutamente no|" +
                "hayır|hayır teşekkürler|yok|olmaz|istemiyorum|İstemiyorum|gerek yok|iptal|iptal et|İptal|İptal et|dur|vazgeç|boş ver|yapma|" +
                "không|không cần|không được|không, cảm ơn|thôi|thôi khỏi|khỏi|hủy|hủy bỏ|đừng|Đừng|đừng làm|Đừng làm|dừng lại|bỏ qua|" +
                "nggak|gak|enggak|нет|не надо|не нужно|стоп|отмена|ні|не треба|скасуй|" +
                // Arabic, with the spellings speech-to-text gives a hamza (أ ا إ), ة / ه and ى / ي.
                "لا|ل[أا]ء?|كلا|لا،? شكر$AN|[إاأ]لغاء|[أا]لغ[يه]?|[أا]لغها|توقف|قف|وقف|[أا]وقف|[أا]وقفه|[أا]وقفها|كف[ىي]|كفاي[ةه]|" +
                "لا تفعل|لا تفعل ذلك|لا تفعل هذا|لا تفعلها|لا تنفذ|لا تنفذه|لا تنفذها|لا تسمح|لا [أا]ريد|لا [أا]وافق|غير موافق|[أا]رفض|رفض|مرفوض|ممنوع|" +
                "لا داعي|لا يهم|[اإ]نس[ىي]?|[اإ]نس[ىي]? ال[أا]مر|دعك من ذلك|دعك من هذا|خلاص|بلاش|" +
                // Persian, with ی / ي, ک / ك and the half-space as speech-to-text writes them. توقف is in the Arabic.
                "نه|نه نه|نه[،,]? ممنون|نه[،,]? مرس$Y|نه[،,]? متش${K}رم|نخ${Y}ر|نه خ${Y}ر|لغو|لغو ${K}ن|لغوش ${K}ن|${K}نسل|${K}نسل ${K}ن|${K}نسلش ${K}ن|" +
                "متوقف ${K}ن|متوقفش ${K}ن|متوقف شو|وا${Y}سا|وا${Y}ستا|ا${Y}ست|ب[ایي]?${Y}ست|بس ${K}ن|بسه|بس است|${K}اف${Y}ه|${K}اف$Y است|" +
                "ن${K}ن|ا${Y}ن ${K}ار رو ن${K}ن|ا${Y}ن ${K}ار را ن${K}ن|انجام نده|انجامش نده|اجرا ن${K}ن|اجراش ن${K}ن|ادامه نده|اجازه نده|اجازه نم$Y${ZW}ده?م|اجازه ن${Y}ست|مجاز ن${Y}ست|" +
                "نم$Y${ZW}خواه?م|لازم ن${Y}ست|ن${Y}از$Y? ن${Y}ست|موافق ن${Y}ستم|مخالفم|قبول ن${Y}ست|قبول ن${K}ن|قبول نم$Y$ZW${K}نم|$TAYID ن${K}ن|$TAYID نم$Y$ZW${K}نم|" +
                "رد|رد ${K}ن|ردش ${K}ن|رد م$Y$ZW${K}نم|ب$Y${ZW}خ${Y}ال|ب$Y${ZW}خ${Y}الش|ب$Y${ZW}خ${Y}ال شو|ب$Y${ZW}خ${Y}الش شو|ولش|ولش ${K}ن|مهم ن${Y}ست|فراموشش ${K}ن|فراموش ${K}ن|" +
                "ه${Y}چ$Y|اصل$AN|ابد$AN|هرگز|به ه${Y}چ وجه|" +
                "아니|아니요|아니오|아뇨|아니야|아니에요|(?:아니|아니요|아뇨)$EDGE(?:괜찮아|괜찮아요|괜찮습니다|됐어|됐어요)|됐어|됐어요|됐습니다|싫어|싫어요|" +
                "안 돼|안돼|안 돼요|안돼요|안 됩니다|하지 마|하지마|하지 마세요|하지 말아 줘|그만|그만해|그만해요|그만하세요|멈춰|중지|중단|" +
                "취소|취소해|취소해 줘|취소해줘|취소해 주세요|취소할게|거부|거절|허용 안 함|허용하지 마|필요 없어|필요없어|필요 없어요|필요 없습니다|" +
                "nie|nie nie|nie$EDGE(?:dziękuję|dzięki)|nie trzeba|nie rób|nie rób tego|nie rób tak|nie zgadzam się|nie zezwalaj|nie pozwalaj|nie zezwalam|nie pozwalam|" +
                "nie chcę|nie ma mowy|w żadnym wypadku|absolutnie nie|odmawiam|odmów|anuluj|anuluj to|przestań|zatrzymaj|zatrzymaj się|zostaw|zostaw to|daj spokój|nieważne|niepotrzebne|" +
                "(?:(?:ไม่|ไม่ใช่|ไม่ได้|ไม่เอา|ไม่ต้อง|ไม่ต้องทำ|ไม่ต้องการ|ไม่ทำ|ไม่อนุญาต|ไม่อนุมัติ|ไม่ตกลง|ไม่โอเค|ไม่เห็นด้วย|ไม่เป็นไร|" +
                "อย่า|อย่าทำ|ห้าม|ห้ามทำ|หยุด|หยุดก่อน|พอ|พอแล้ว|ยกเลิก|ปฏิเสธ|ช่างมัน|ช่างเถอะ|เปล่า)$THAI_POLITE$EDGE)+(?:ขอบคุณ$THAI_POLITE)?|" +
                "ne|ne ne|nene|ne$EDGE(?:děkuji|děkuju|díky)|nechci|to nechci|nedělej|nedělejte|nedělej to|nedělejte to|nepovolit|nepovoluj|nepovolujte|nepovoluji|nepovoluju|" +
                "nesouhlasím|zamítnout|zamítám|odmítnout|odmítám|zrušit|zruš|zrušte|zruš to|zrušte to|přestaň|přestaňte|zastav|zastavte|zastavit|nech to|nechte to|nech to být|nechte to být|" +
                "raději ne|radši ne|určitě ne|rozhodně ne|v žádném případě|ani náhodou|není potřeba|není třeba|" +
                "nie$EDGE(?:ďakujem|vďaka)|nechcem|to nechcem|nerob|nerobte|nerob to|nerobte to|nepovoliť|nepovoľ|nepovoľte|nepovoľuj|nepovoľujte|nepovoľujem|" +
                "nesúhlasím|zamietnuť|zamietam|odmietnuť|odmietam|zrušiť|prestaň|prestaňte|zastaviť|nechaj to|nechajte to|nechaj tak|nechajte tak|nechaj to tak|nechajte to tak|" +
                "radšej nie|určite nie|rozhodne nie|samozrejme že nie|teraz nie|v žiadnom prípade|nie je potrebné|nie je to potrebné|netreba|to netreba|nikdy|zabudni na to|zabudnite na to|" +
                "no$EDGE(?:gràcies|moltes gràcies)|no no|no ho facis|no ho fes|no ho executis|no ho permetis|no permetis|no ho permeto|no ho autoritzo|no vull|no ho vull|no cal|no fa falta|" +
                "no hi estic d'acord|no hi estic d’acord|millor no|ara no|encara no|és clar que no|És clar que no|esclar que no|clar que no|segur que no|de cap manera|ni parlar-ne|ni pensar-hi|mai|" +
                "denega|denega-ho|ho denego|rebutja|rebutja-ho|ho rebutjo|cancel·la|cancel·la-ho|atura|atura't|atura’t|atura-ho|deixa-ho|deixa-ho estar|deixa-ho córrer|oblida-ho|oblida't-en|oblida’t-en|no importa|" +
                "ne$EDGE(?:hvala|hvala lijepa|hvala ti|hvala vam)|hvala$EDGE(?:ne)|nemoj|nemojte|nemoj to|nemojte to|nemoj to raditi|nemojte to raditi|ne radi to|ne radite to|" +
                "ne želim|ne želim to|to ne želim|neću|ne dopusti|ne dopustite|ne dopuštam|nije dopušteno|ne dozvoli|ne dozvolite|ne dozvoljavam|ne odobravam|ne slažem se|" +
                "odbij|odbijte|odbij to|odbijam|otkaži|otkažite|odustani|odustanite|odustajem|prekini|prekinite|prestani|prestanite|zaustavi|zaustavite|zaustavi se|stani|stanite|" +
                "pusti|pusti to|pustite to|ostavi|ostavi to|ostavite to|zaboravi|zaboravi to|zaboravite to|radije ne|bolje ne|sigurno ne|naravno da ne|nikako|nipošto|ni slučajno|" +
                "ni u kojem slučaju|ne sada|ne treba|nije potrebno|nema potrebe|nema šanse|nikad|nikada|nije važno|" +
                "не|не не|не$EDGE(?:благодаря|мерси|благодаря ти|благодаря ви)|благодаря$EDGE(?:не)|недей|недейте|недей да го правиш|недейте да го правите|не го прави|не го правете|" +
                "не искам|не го искам|не разрешавай|не разрешавайте|не разрешавам|не е разрешено|не позволявай|не позволявам|не одобрявам|не съм съгласен|не съм съгласна|" +
                "отказ|отказвам|откажи|откажете|отхвърли|отхвърлете|отхвърлям|отмени|отменете|отмени го|прекрати|прекратете|спри|спрете|спри се|стига|стоп|" +
                "остави|остави го|оставете го|забрави|забрави го|забравете го|зарежи|зарежи го|по-добре не|по-скоро не|разбира се,? че не|естествено,? че не|със сигурност не|" +
                "в никакъв случай|за нищо на света|категорично не|абсолютно не|няма начин|не сега|не трябва|не е нужно|не е необходимо|няма нужда|никога|няма значение|" +
                "ne$EDGE(?:hvala lepa|najlepša hvala)|nikar|nikar to|nikar ne|ne delaj tega|ne delajte tega|ne naredi tega|ne naredite tega|ne stori tega|ne storite tega|tega ne|" +
                "ne želim|tega ne želim|nočem|tega nočem|ne dovoli|ne dovolite|ne dovolim|ne dovoljujem|ni dovoljeno|ne odobri|ne odobravam|ne strinjam se|se ne strinjam|" +
                "zavrni|zavrnite|zavrni to|zavračam|prekliči|prekličite|prekliči to|preklic|prekini|prekinite|nehaj|nehajte|ustavi|ustavite|ustavi se|ustavi to|stoj|dovolj|" +
                "pusti|pusti to|pustite to|pusti pri miru|opusti|pozabi|pozabi to|pozabite|pozabite to|raje ne|rajši ne|bolje ne|gotovo ne|zagotovo ne|seveda ne|seveda,? da ne|" +
                "nikakor|nikakor ne|sploh ne|absolutno ne|v nobenem primeru|pod nobenim pogojem|ne zdaj|zdaj ne|še ne|ni treba|ni potrebno|ni potrebe|ni govora|ni šans|nikoli|ni pomembno|" +
                "nem|nem nem|nem$EDGE(?:köszönöm|köszi|kösz)|köszönöm,? nem|nem kell|nem szükséges|nem szeretném|nem akarom|nem engedem|nem engedélyezem|nem értek egyet|" +
                "ne engedd|ne engedje|ne engedélyezd|ne engedélyezze|ne csináld|ne csinálja|ne csináld ezt|ne csinálja ezt|ne tedd|ne tegye|ne folytasd|ne folytassa|" +
                "elutasítás|elutasítom|utasítsd el|utasítsa el|mégse|mégsem|hagyd|hagyja|hagyd abba|hagyja abba|állj|Állj|állj le|Állj le|álljon le|Álljon le|megállj|" +
                "mindegy|inkább ne|inkább nem|semmiképp|semmiképpen|semmi esetre sem|szó sem lehet róla|dehogy|dehogyis|soha|kizárt|felejtsd el|felejtse el|" +
                "biztosan nem|természetesen nem|persze,? hogy nem|" +
                "nu|nu nu|nu$EDGE(?:mulțumesc|mersi)|nu e nevoie|nu este nevoie|nu trebuie|nu vreau|nu acum|nu face asta|nu o face|nu fă asta|nu permite|nu permit|nu aprob|nu accept|" +
                "nu sunt de acord|nu e în regulă|nu se poate|nu rula|nu continua|refuz|refuză|respinge|resping|anulează|anulează asta|anuleaz-o|oprește|oprește-te|oprește asta|stai|" +
                "renunță|renunț|las-o|las-o baltă|las-o așa|lasă|lasă asta|lasă așa|nu contează|nici vorbă|nici gând|în niciun caz|În niciun caz|sub nicio formă|categoric nu|" +
                "sigur nu|sigur că nu|bineînțeles că nu|desigur că nu|mai bine nu|niciodată|" +
                "nee|neen|nee nee|nee hoor|nee$EDGE(?:dank je|dank je wel|dankjewel|dank u|bedankt)|niet doen|doe het niet|doe dat niet|doe maar niet|niet uitvoeren|" +
                "niet toestaan|sta niet toe|sta het niet toe|ik sta het niet toe|niet akkoord|niet mee eens|ik ben het er niet mee eens|ik wil het niet|ik wil niet|" +
                "hoeft niet|het hoeft niet|niet nodig|is niet nodig|niet nu|liever niet|weiger|weigeren|ik weiger|afwijzen|wijs af|wijs het af|annuleer|annuleren|annuleer het|" +
                "stoppen|stop maar|hou op|houd op|laat maar|laat maar zitten|laat het|laat het maar|laat zitten|vergeet het|vergeet het maar|maakt niet uit|" +
                "geen sprake van|geen denken aan|in geen geval|echt niet|zeker niet|natuurlijk niet|absoluut niet|helemaal niet|nooit|" +
                "nej|nej nej|nejdå|nej då|nej$EDGE(?:tack|tack så mycket)|nix|gör inte det|gör det inte|gör inte så|kör inte|tillåt inte|tillåt det inte|jag tillåter det inte|" +
                "godkänn inte|godkänn det inte|jag godkänner det inte|inte tillåtet|jag vill inte|jag vill inte det|det vill jag inte|det behövs inte|behövs inte|inte nu|helst inte|" +
                "neka|neka det|jag nekar|avböj|avslå|avbryt|avbryt det|stoppa|stopp|sluta|låt bli|låt det vara|strunt i det|strunta i det|glöm det|det kvittar|" +
                "aldrig|aldrig i livet|absolut inte|självklart inte|såklart inte|naturligtvis inte|verkligen inte|inte alls|under inga omständigheter|" +
                "nej|nej nej|nej$EDGE(?:tak|mange tak|ellers tak)|ellers tak|niks|næ|gør det ikke|gør ikke det|kør ikke|kør det ikke|tillad ikke|tillad det ikke|jeg tillader det ikke|" +
                "godkend ikke|godkend det ikke|jeg godkender det ikke|ikke tilladt|jeg vil ikke|det vil jeg ikke|jeg vil ikke have det|det behøves ikke|behøves ikke|ikke nødvendigt|" +
                "det er ikke nødvendigt|ikke nu|helst ikke|hellere ikke|afvis|afvis det|jeg afviser|jeg afviser det|annuller|annullér|annuller det|afbryd|afbryd det|stop det|stands|" +
                "lad være|lad være med det|lad det være|lad det ligge|glem det|drop det|pyt|pyt med det|det er lige meget|aldrig|aldrig i livet|absolut ikke|selvfølgelig ikke|naturligvis ikke|" +
                "bestemt ikke|helt sikkert ikke|slet ikke|på ingen måde|under ingen omstændigheder|" +
                "ei|ei ei|ei$EDGE(?:kiitos|kiitti)|en|en halua|en halua sitä|en salli|en salli sitä|en hyväksy|en hyväksy sitä|ei käy|se ei käy|ei sovi|se ei sovi|ei nyt|ei tarvitse|ei tarvi|" +
                "ei ole tarpeen|ei ole sallittu|ei sallita|mieluummin ei|mielummin ei|ei mielellään|ei missään nimessä|ei missään tapauksessa|ei ikinä|ei koskaan|ei todellakaan|ei tietenkään|ei suinkaan|" +
                "(?:älä|Älä)(?: tee| tee sitä| tee niin| aja| aja sitä| suorita| suorita sitä| salli| salli sitä| hyväksy| hyväksy sitä| jatka)?|" +
                "estä|estä se|kiellä|kiellä se|kiellän|kielletty|hylkää|hylkää se|hylkään|peruuta|peruuta se|peru|peru se|lopeta|lopeta se|seis|pysäytä|pysäytä se|keskeytä|keskeytä se|" +
                "anna olla|jätä se|jätä tekemättä|jätä väliin|unohda|unohda se|unohda koko juttu|" +
                "nei|nei nei|neida|nei da|niks|nei$EDGE(?:takk|tusen takk|takk skal du ha|ellers takk)|ellers takk|ikke gjør det|ikke gjør dette|gjør det ikke|gjør ikke det|ikke kjør|ikke kjør det|" +
                "ikke tillat|ikke tillat det|jeg tillater det ikke|ikke godkjenn|ikke godkjenn det|jeg godkjenner det ikke|ikke tillatt|jeg vil ikke|jeg vil ikke det|det vil jeg ikke|jeg vil ikke ha det|" +
                "det trengs ikke|trengs ikke|ikke nødvendig|det er ikke nødvendig|ikke nå|helst ikke|avslå|avslå det|jeg avslår|avvis|avvis det|avbryt|avbryt det|stopp|stopp det|slutt|" +
                "la være|la være med det|la det være|la det ligge|glem det|bare glem det|dropp det|det er det samme|det er ikke så farlig|aldri|aldri i livet|absolutt ikke|selvfølgelig ikke|selvsagt ikke|" +
                "naturligvis ikke|helt sikkert ikke|slett ikke|overhodet ikke|på ingen måte|under ingen omstendigheter|ikke i det hele tatt|" +
                "$GREEK_NO|" +
                "不要|不用|不行|不|别|別|算了|取消|拒絕|いいえ|いや|だめ|ダメ|やめて|キャンセル)$EDGE$",
            RegexOption.IGNORE_CASE,
        )

    internal val ALWAYS =
        Regex(
            "^$EDGE(?:(?:yes|yeah|yep|sure|ok|okay|ja|si|sí|sì|certo|oui|sim|ya|iya|да|так|da|evet|tamam|có|Có|vâng|ừ|Ừ|được|Được|نعم|[أا]جل|[أاإ]يو[هةا]|موافق|تمام|طيب|[أا]وكي|بله|[آا]ره|باشه|حتم$AN|البته|او$K$Y|네|예|응|좋아|그래|tak|dobrze|jasne|ano|jo|jasně|dobře|áno|Áno|jasné|dobre|samozrejme|v poriadku|dobro|naravno|svakako|može|u redu|seveda|lahko|v redu|prav|velja|добре|разбира се|може|ок|окей|d'acord|d’acord|és clar|És clar|esclar|i tant|endavant|molt bé|perfecte|igen|persze|jó|rendben|oké|bine|sigur|desigur|de acord|în regulă|În regulă|jazeker|oké|okee|goed|is goed|prima|zeker|akkoord|japp|jajamän|javisst|visst|absolut|självklart|okej|jep|jeps|selvfølgelig|naturligvis|helt sikkert|fint|jepp|japp|javisst|jada|joda|okei|greit|selvsagt|absolutt|kyllä|joo|juu|jees|okei|selvä|hyvä|toki|totta kai|tottakai|tietysti|tietenkin|$GREEK_YES|$THAI_OK)$EDGE|(?:是|好|對|はい)$EDGE)?" +
                "(?:allow always|always|permet sempre|permet-ho sempre|sempre permès|cada vegada|cada cop|immer|siempre|toujours|sempre|selalu|всегда|завжди|总是|始终|一直|永远|總是|始終|永遠|一律|いつも|常に|ずっと|her zaman|hep|daima|consenti sempre|luôn luôn|luôn cho phép|cho phép luôn|luôn|" +
                // Arabic: دائما with ئ or ي, and "allow always" in the orders it is said.
                "(?:(?:[أاإ]سمح|[أاإ]سمح به|[أاإ]سمح بذلك|السماح|سماح)$EDGE)?دا[ئي]م$AN|سماح دائم|دوم$AN|على الدوام|في كل مر[ةه]|كل مر[ةه]|" +
                // Persian: همیشه, the card's word, and "allow always" in the orders it is said. دائما is in the Arabic.
                "(?:(?:اجازه بده|اجازه|مجاز)$EDGE)?(?:برا$Y )?هم${Y}شه|اجازه هم${Y}شگ$Y|هم${Y}شگ$Y|همواره|هر بار|هر دفعه|دا\\u06CCم$AN|항상|늘|언제나|매번|계속(?= 허용)|(?:(?:zezwalaj|zezwól|pozwalaj|pozwól)$EDGE)?zawsze|za każdym razem|(?:(?:povolit|povol|povoluj|povolovat)$EDGE)?(?:vždycky|vždy|pokaždé)|(?:(?:povoliť|povoľ|povoľte|povoľuj|povoľovať)$EDGE)?(?:vždy|navždy|zakaždým)|(?:(?:dopusti|dopustite|dopuštaj|dopuštajte|dozvoli|dozvolite)$EDGE)?(?:uvijek|zauvijek|svaki put)|(?:(?:dovoli|dovolite|dovoljuj|dovoljujte)$EDGE)?(?:vedno|za vedno|zmeraj|vsakič|vsakokrat)|(?:(?:разреши|разрешете|разрешавай|разрешавайте|разрешаване|позволи|позволявай)$EDGE)?(?:винаги|завинаги|всеки път)|(?:(?:engedélyezés|engedélyezd|engedélyezze|engedélyezem)$EDGE)?(?:mindig|mindenkor|minden alkalommal|mindannyiszor)|(?:(?:permite|permit|permite asta)$EDGE)?(?:întotdeauna|Întotdeauna|mereu|totdeauna|de fiecare dată)|(?:(?:toestaan|sta|sta het)$EDGE)?(?:altijd|elke keer|iedere keer|telkens)|(?:(?:tillåt|tillåt det|godkänn)$EDGE)?(?:alltid|varje gång|jämt)|(?:(?:tillad|tillad det|godkend)$EDGE)?(?:altid|hver gang)|(?:(?:tillat|tillat det|godkjenn)$EDGE)?(?:alltid|hver gang|bestandig)|(?:(?:salli|salli se|hyväksy)$EDGE)?(?:aina|joka kerta|joka kerran)|(?:$GREEK_ALLOW$EDGE)?$GREEK_ALWAYS|(?:อนุญาต$EDGE)?(?:ทุกครั้ง|เสมอ|ตลอดเวลา|ตลอดไป|ตลอด)$THAI_POLITE)" +
                "(?:$EDGE(?:allow it|allow|erlauben|autoriser|izin ver|consenti|autorizza|cho phép|[أاإ]سمح|[أاإ]سمح به|[أاإ]سمح بذلك|السماح|سماح|مسموح|اجازه بده|اجازه م$Y${ZW}ده?م|اجازه|مجاز|مجازه|مجاز است|مجاز باشه|مجاز باشد|허용|허용해|허용해 줘|허용해줘|허용해 주세요|허용해주세요|허용해요|허용합니다|허용할게|zezwalaj|zezwól|zezwalam|pozwalaj|pozwól|povolit|povol|povoluj|povolovat|povoliť|povoľ|povoľte|povoľuj|povoľovať|dopusti|dopustite|dopuštaj|dopuštajte|dopušteno|dozvoli|dozvolite|dovoli|dovolite|dovolim|dovoljuj|dovoljujte|dovoljeno|разреши|разрешете|разрешавай|разрешавайте|разрешавам|разрешаване|разрешено|позволи|позволявай|позволявам|permet|permet-ho|ho permeto|engedélyezés|engedélyezd|engedélyezze|engedélyezem|engedélyezheted|engedélyezheti|engedd|engedje|permite|permit|permite asta|toestaan|toe|sta toe|sta het toe|tillåt|tillåt det|godkänn|tillad|tillad det|godkend|tillat|tillat det|tillatt|godkjenn|salli|salli se|sallittu|hyväksy|$GREEK_ALLOW|อนุญาต$THAI_POLITE|允许|允許|許可))?$EDGE$",
            RegexOption.IGNORE_CASE,
        )
}

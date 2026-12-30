# Translations

How the launcher's text should read in each language. Read this before adding or
changing anything in `app/src/main/res/values-*/`. `TranslationsTest` checks what
a test can: missing strings, placeholders, plural forms, German case and the
wrong form of address. Whether a sentence reads well is up to you.

## Everywhere

- Translate what the English means on its screen, not its words. The comments in
  `res/values/strings_*.xml` say where a string shows.
- The tone is casual, short and plain. No official or marketing language.
- Labels sit in narrow rows. If a translation is much longer than the English,
  look for a shorter word.
- Where the English starts in lower case, so does the translation, except for
  names and acronyms (GPU, SMS) and what the language always capitalizes.
- Linux is written as in the English string, `linux` or `Linux`. Korean always
  capitalizes it.
- Keep as they are: names (Omalauncher, Omaracle, Omarchy, Arch, Claude Code, GitHub),
  commands, paths, file names and `owl`.
- Keep every placeholder (`%1$s`). They may move. A plural form that stands for
  exactly one number may leave the number out. A form that also covers other
  numbers (Russian and Ukrainian `one`: 1, 21, 31) keeps it.
- `%1$s` is often a name whose gender and ending you don't know. Build the
  sentence so it needs neither. The same goes for a value like "nothing", which
  needs a negated verb in some languages: `drawer: %1$s` always works.
- In Arabic and Persian, names and paths inside a sentence are wrapped in
  U+2068 and U+2069, as the strings there do.

## Address

| Folder | Language | Address |
|---|---|---|
| ar | Arabic | neutral: verbal nouns for actions, masculine singular where a command is needed; no tanween or optional vowel marks (أيضا, لاحقا); accessibility is "تسهيل الاستخدام" and restricted settings "الإعدادات المحظورة", as in Android; the voice bubble is "زر الصوت العائم"; "tap" on something is "انقر على" |
| b+zh+Hant | Traditional Chinese | 你, Taiwanese terms: 家目錄 for the home folder, 這支手機 for this phone; the voice bubble is "浮動按鈕"; a space between Chinese and Latin text; the Files app is 「檔案」, in quotation marks, since 檔案 alone is a file |
| bg | Bulgarian | formal: вие, lower case, nouns for actions on labels (инсталиране, премахване); Voice is "Глас", the launcher "лаунчер", the app drawer "списък с приложения"; text-to-speech is "синтезиран говор", as in Android; saving is "запазване", a log "журнал", a coding agent "агент за програмиране" |
| ca | Catalan | informal: tu, commands on labels (instal·la, treu), infinitives for the install's stages; Voice is "Veu", the strip "tira d'aplicacions", the voice bubble "bombolla", as Android calls bubbles; "widget" and "launcher" stay as they are; the text-to-speech settings are "configuració de text a parla" and default is "predeterminat", as in Android |
| cs | Czech | formal: vy, lower case; infinitives for actions on labels (nainstalovat, odebrat); "widget" and "launcher" are declined (widgety, launcheru); Voice is "Hlas", the voice bubble "plovoucí tlačítko", the prompt bar "zadávací řádek" |
| da | Danish | informal: du; location is "lokation", as in Android; "når" is only "when", never "reaches" |
| de | German | informal: du, all lower case wherever the English is; Voice is "Sprechen" |
| el | Greek | informal: εσύ, nouns for actions on labels; "widget" and "launcher" stay as they are; reading aloud is "φωναχτά"; "κίνηση" is a gesture, an animation is "εφέ" |
| es | Spanish | informal: tú, words understood in Spain and Latin America |
| fa | Persian | polite: شما; the voice bubble is "حبابک", as Android calls bubbles; loading is "بار کردن", downloading "بارگیری", uploading "بارگذاری"; no hamza on a final ه (برنامه, not برنامهٔ); the agent's reply is "جواب", a server's response "پاسخ" |
| fi | Finnish | informal: sinä, mostly through verb endings; Voice is "Puhe", the launcher "käynnistin"; a full-screen widget is "koko näytön widget", never "face" |
| fr | French | informal: tu; Voice is "Voix" and its bubble "bulle", "widget" and "launcher" stay as they are; "touche" in instructions; never "plus de" for "more", it also reads as "no more"; a no-break space before : ; ? ! » and after «; the launcher's news are "actualités", the store tab "nouveautés"; KB is "Ko" |
| hr | Croatian | formal: vi, lower case; buttons are short singular imperatives (dopusti, ukloni), as in Android; the launcher is "pokretač", "widget" is declined (widgeti, widgeta); sync is "sinkronizirati", as in Android |
| hu | Hungarian | informal: te, also in the store listing and the `.owl` sets; nouns for actions on labels (telepítés, eltávolítás); Voice is "Hang", its bubble "lebegő gomb", the prompt bar "beviteli sáv", a GitHub repo "repó"; "widget" and "launcher" take endings (widgetek, launchert); phone folders are "telefonos mappák"; the Files app is "Fájlok" and takes endings (a Fájlokban) |
| in | Indonesian | informal: kamu, -mu on nouns (widget-mu, jawabanmu); "tidak bisa", not "tidak dapat"; the voice bubble is "balon", as Android calls bubbles; "text-to-speech" and "login" stay as in Android |
| it | Italian | informal: tu, commands on buttons (installa, rimuovi), nouns for work in progress (installazione di…); Voice is "Voce", without an article; the voice bubble is "bolla", as Android calls bubbles; "widget" and "launcher" stay as they are; no article or "al" right before a number or date (al 80% is wrong) |
| ja | Japanese | polite: です/ます in sentences, plain nouns on labels; no あなた (自分 where needed); Voice stays "Voice", its bubble is "Voice のバブル", as Android calls bubbles; an update is "更新", logging in "ログイン" |
| ko | Korean | polite: -세요 for requests, -습니다 for statements, plain nouns on labels; setting up Linux is "설치" ("설정" is settings), the voice bubble is "플로팅 버튼"; "사용 안 함" with spaces; line wrapping is "자동 줄바꿈"; "페이지 N개" counts pages, "N페이지" is a page number |
| nb | Norwegian (Bokmål) | informal: du; "widget" (widgeten, widgeter) and "launcher" stay as they are; preview is "forhåndsvis", opacity "opasitet"; "når" is only "when", never "reaches" |
| nl | Dutch | informal: je; a coding agent is "hij"; permissions are "rechten", as in Android; the voice bubble is "zwevende spraakknop"; "widget" and "launcher" stay as they are |
| pl | Polish | informal: ty, avoiding gendered past forms; Voice is "Głos", the voice bubble is "dymek", as Android calls bubbles; "linux" and "launcher" are declined (linuksa, launchera) |
| pt | Brazilian Portuguese | você; gaps are "espaço entre widgets" and "margem externa" |
| ro | Romanian | informal: tu; buttons are short imperatives (instalează, elimină), what is happening is impersonal (se instalează, se citește); Voice is "Voce", the voice bubble "buton flotant" |
| ru | Russian | formal: вы, lower case; a foldable's screens are "внешний экран" and "внутренний экран", "главный экран" is only the home screen; units are Cyrillic (КБ, МБ, ГБ) |
| sk | Slovak | formal: vy, lower case; "widget" and "launcher" are declined (widgety, launchera); a full-screen widget is "celoobrazovkový widget", the app drawer "zásuvka", tapping "klepnúť" |
| sl | Slovenian | formal: vi, lower case; buttons are short singular imperatives (dovoli, odstrani), as in Android; plurals have a dual; a widget is "pripomoček", the launcher "zaganjalnik", the app drawer "predal z aplikacijami", Voice is "Glas"; a settings path after "v" takes the locative (v nastavitvah › slog); work apps are "delovne aplikacije" |
| sv | Swedish | informal: du; the prompt bar is "promptraden", the call log "samtalshistorik" |
| th | Thai | neutral and polite, คุณ where needed, no ครับ/ค่ะ; Voice stays "Voice", its bubble is "บับเบิล Voice"; Files inside a sentence is "แอปไฟล์" |
| tr | Turkish | informal: sen; Voice is "Ses", the voice bubble "ses baloncuğu", as Android calls bubbles; the launcher is "başlatıcı", "widget" takes its endings after an apostrophe (widget’lar); no case endings on placeholders: add a noun (%1$s ajanına); the lock-the-screen feature is "ekran kilitleme" |
| uk | Ukrainian | formal: ви, lower case; setting up Linux is "встановлення"; units are Cyrillic (КБ, МБ, ГБ) |
| vi | Vietnamese | bạn; a widget is "tiện ích", "launcher" stays; removing is "gỡ", only Linux itself and files are "xóa"; "more" is "khác" or "xem thêm", never a bare "thêm" (add); the voice bubble is "bong bóng", as Android calls bubbles |
| zh | Simplified Chinese | 你, mainland terms; the voice bubble is "悬浮球", a coding agent "编程智能体", a full-screen widget "全屏小组件"; inside a sentence, Files and Voice are in quotes (“文件”, “语音”); location is "位置信息", as in Android |

## Terms

One thing has one name. The strings that name a thing are the glossary, so look
the word up there and use the same one inside sentences:

| Thing | String |
|---|---|
| widget, full-screen widget, app | `store_kind_widget`, `store_kind_face`, `store_kind_app` |
| panel, keybar, strip | `store_kind_panel`, `store_kind_keybar`, `store_kind_strip` |
| wallpaper, theme | `store_kind_wallpaper`, `style_theme` |
| home screen, the home page | `style_home_screen`, `pages_home` |
| the home folder (`/root`) | `files_home` |
| page, gesture, package | `settings_pages`, `settings_gestures`, `packages_title` |
| coding agent | `settings_agents` |
| store, launcher | `store_widgets_title`, `settings_launcher_updates` |
| retry, remove, uninstall | `settings_retry`, `store_remove`, `store_uninstall` |

`grep -rh 'name="store_kind_face"' app/src/main/res/values-*` shows one in every
language.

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
| ar | Arabic | neutral: verbal nouns for actions, masculine singular where a command is needed |
| b+zh+Hant | Traditional Chinese | 你, Taiwanese terms |
| bg | Bulgarian | formal: вие, lower case, nouns for actions on labels (инсталиране, премахване); Voice is "Глас", the launcher "лаунчер", the app drawer "списък с приложения" |
| ca | Catalan | informal: tu, commands on labels (instal·la, treu); Voice is "Veu", "widget" and "launcher" stay as they are |
| cs | Czech | formal: vy, lower case |
| da | Danish | informal: du |
| de | German | informal: du, all lower case wherever the English is |
| el | Greek | informal: εσύ, nouns for actions on labels; "widget" and "launcher" stay as they are |
| es | Spanish | informal: tú, words understood in Spain and Latin America |
| fa | Persian | polite: شما |
| fi | Finnish | informal: sinä, mostly through verb endings; Voice is "Puhe", the launcher "käynnistin" |
| fr | French | informal: tu |
| hr | Croatian | formal: vi, lower case; buttons are short singular imperatives (dopusti, ukloni), as in Android; the launcher is "pokretač", "widget" is declined (widgeti, widgeta) |
| hu | Hungarian | informal: te |
| in | Indonesian | informal: kamu, -mu on nouns (widget-mu, jawabanmu); "tidak bisa", not "tidak dapat"; the voice bubble is "balon", as Android calls bubbles; "text-to-speech" and "login" stay as in Android |
| it | Italian | informal: tu |
| ja | Japanese | polite: です/ます in sentences, plain nouns on labels |
| ko | Korean | polite: -세요 for requests, -습니다 for statements, plain nouns on labels |
| nb | Norwegian (Bokmål) | informal: du; "widget" (widgeten, widgeter) and "launcher" stay as they are |
| nl | Dutch | informal: je |
| pl | Polish | informal: ty, avoiding gendered past forms |
| pt | Brazilian Portuguese | você |
| ro | Romanian | informal: tu |
| ru | Russian | formal: вы, lower case |
| sk | Slovak | formal: vy, lower case; "widget" and "launcher" are declined (widgety, launchera) |
| sl | Slovenian | formal: vi, lower case; buttons are short singular imperatives (dovoli, odstrani), as in Android; plurals have a dual; a widget is "pripomoček", the launcher "zaganjalnik", the app drawer "predal z aplikacijami", Voice is "Glas" |
| sv | Swedish | informal: du |
| th | Thai | neutral and polite, คุณ where needed, no ครับ/ค่ะ |
| tr | Turkish | informal: sen |
| uk | Ukrainian | formal: ви, lower case |
| vi | Vietnamese | bạn |
| zh | Simplified Chinese | 你 |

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

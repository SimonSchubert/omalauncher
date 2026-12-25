---
name: fork-translations
description: Use when adding or changing OmaLauncher++ UI text, when lint reports MissingTranslation (often after an upstream merge brought a new language without the fork's strings), when a stock widget's strings { } set lacks a language, or when asked to translate the fork into a language.
---

# Translate OmaLauncher++'s text

The fork's own text lives in its own `strings_<feature>.xml` files (see the
fork-feature skill), in English and every language the app has:
`ls -d app/src/main/res/values-*`, the `b+zh+Hant` folder for Traditional
Chinese included. `HardcodedTextTest` catches literal UI text, and lint's
`MissingTranslation` catches a key missing in a language.

## One string

```sh
scripts/add-string.py <area> <key> en='...' de='...' fr='...' ...   # every language, in one call
```

It writes the string to `strings_<area>.xml` in every folder, escapes quotes,
and refuses missing languages, placeholders that differ from the English, and
German capitalised where the English isn't. To change a string, change it in
every language.

## A language that lacks the fork's strings

After a merge brings a new upstream language, lint lists every fork key it
lacks:

```sh
./gradlew :app:lintFossDebug
grep '\[MissingTranslation\]' app/build/reports/lint-results-fossDebug.txt   # one line per key: which key, which languages
```

Translate them all in one pass, file by file, writing into the new
`values-<lang>/strings_<area>.xml`, the same keys in the same order as English.
For more than a few hundred strings, split the files between subagents, then
check their output: every key there, placeholders like `%1$s` and `%d` the
same as English, `\'` and `\"` escaped, and `\n` kept. Also add the fork's
keys to that language's set in each stock widget's `strings { }`
(`ExamplesTest` checks them).

## Plurals

Text with a count ("3 keys added") is a `<plurals>`, not a string with a
number, and `add-string.py` doesn't write those. Write it by hand into
`strings_<area>.xml` in `values/` and every `values-*`, with the quantities
that language has, not English's `one` and `other`. Copy them from a
`<plurals>` already in that language's files (`strings_ssh.xml` has one):

| quantities | languages |
|---|---|
| `other` | Japanese, Chinese (`zh` and Traditional), Korean, Vietnamese, Indonesian, Thai |
| `one`, `other` | English, German, Dutch, Danish, Swedish, Norwegian, Finnish, Greek, Turkish, Hungarian, Persian |
| `one`, `many`, `other` | Spanish, French, Italian, Portuguese |
| `one`, `few`, `other` | Romanian |
| `one`, `few`, `many`, `other` | Russian, Ukrainian, Polish, Czech, Slovak |
| `zero`, `one`, `two`, `few`, `many`, `other` | Arabic |

`TranslationsTest` checks them.

Every item keeps the English placeholder (`%d`). Code reads it with
`pluralStringResource(R.plurals.<key>, count, count)`, or `getQuantityString`
outside Compose.

## What stays English

Agent prompts, owl compiler errors, log lines, the guest's AGENTS.md
(`AgentGuide.kt`), `omalauncher` command output, and the stock `.owl` files'
code (only their `strings { }` sets are translated). Agents and scripts read
these, not users.

## Tone

Read [docs/translations.md](../../../docs/translations.md): it is upstream's,
and says for every language how it addresses the user (Hungarian is informal
since the merge of 2.3.0) and which words it uses for what.
`TranslationsTest` catches some wrong forms of address, not all.

For a language it leaves out, read its `strings_settings.xml` first and
keep to it. Use the words that language's Android uses for its own settings
(notification shade, accessibility, Do Not Disturb), since users look for
those. Keep proper names and commands as they are: OmaLauncher++, Omarchy,
Linux, pacman, `style.toml`, `omalauncher`.

## A new language

A language upstream doesn't have is mostly upstream's work: the whole app,
the stock widgets' `strings { }`, Voice's yes and no words, and the language
list in `system/AppLanguage.kt`. Suggest offering it upstream (send-upstream
skill). Commit 2b90f650 (Hungarian) shows everything one touches.

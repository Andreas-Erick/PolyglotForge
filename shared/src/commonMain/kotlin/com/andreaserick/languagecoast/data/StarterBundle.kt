package com.andreaserick.languagecoast.data

/**
 * The first sentences of a new coast, translated ahead of time and shipped with the app, so that the very
 * first session can start at once: before the phone has downloaded its translation pack, and before an AI
 * provider is set up (on an iPhone there is no on-device translation, and the phone's own translator doesn't
 * know every language, so without them the first session would have nothing to offer).
 *
 * They are [PhraseBank] greetings that read the same for everyone: no gender of the speaker, and polite
 * enough for anyone. Where a language has no such way of saying one (Portuguese "thank you" depends on who
 * says it), that one is null and left out. The first [FIRST_SESSION] open the first session; the rest are
 * there for its bonus round, and otherwise wait behind what is prepared for the learner's goal (see
 * [inOfferOrder]).
 */
object StarterBundle {

    /** The sentences, in English as the bank has them, in the order they are offered. */
    val SENTENCES: List<String> = listOf(
        "Hello, how are you?", "Thank you very much.", "Yes, please.",
        "Good morning!", "Good evening!", "Have a nice day!", "No problem.", "See you later."
    )

    /** How many of them come before the sentences prepared for the learner's goal. */
    const val FIRST_SESSION = 3

    /** The island they go on, as in the [PhraseBank]. */
    const val CATEGORY = "Greetings"

    private const val EMOJI = "👋"

    /** [SENTENCES] in each language, by the language's English name (as in [Languages.ALL]); null where one is left out. */
    internal val TRANSLATIONS: Map<String, List<String?>> = mapOf(
        "English" to SENTENCES,
        "Spanish" to listOf("Hola, ¿qué tal?", "Muchas gracias.", "Sí, por favor.", "¡Buenos días!", "¡Buenas noches!", "¡Que tengas un buen día!", "No hay problema.", "Hasta luego."),
        "French" to listOf("Bonjour, comment allez-vous ?", "Merci beaucoup.", "Oui, s'il vous plaît.", "Bonjour !", "Bonsoir !", "Bonne journée !", "Pas de problème.", "À plus tard."),
        "German" to listOf("Hallo, wie geht's?", "Vielen Dank.", "Ja, bitte.", "Guten Morgen!", "Guten Abend!", "Einen schönen Tag noch!", "Kein Problem.", "Bis später."),
        "Italian" to listOf("Ciao, come stai?", "Grazie mille.", "Sì, per favore.", "Buongiorno!", "Buonasera!", "Buona giornata!", "Nessun problema.", "A più tardi."),
        "Portuguese" to listOf("Olá, tudo bem?", null, "Sim, por favor.", "Bom dia!", "Boa noite!", "Tenha um bom dia!", "Sem problema.", "Até logo."),
        "Romanian" to listOf("Bună, ce mai faci?", "Mulțumesc foarte mult.", "Da, te rog.", "Bună dimineața!", "Bună seara!", "O zi bună!", "Nicio problemă.", "Pe mai târziu."),
        "Dutch" to listOf("Hallo, hoe gaat het?", "Dank je wel.", "Ja, graag.", "Goedemorgen!", "Goedenavond!", "Fijne dag nog!", "Geen probleem.", "Tot later."),
        "Swedish" to listOf("Hej, hur mår du?", "Tack så mycket.", "Ja, tack.", "God morgon!", "God kväll!", "Ha en trevlig dag!", "Inga problem.", "Vi ses senare."),
        "Danish" to listOf("Hej, hvordan har du det?", "Mange tak.", "Ja tak.", "Godmorgen!", "Godaften!", "Hav en god dag!", "Det er ikke noget problem.", "Vi ses senere."),
        "Norwegian" to listOf("Hei, hvordan har du det?", "Tusen takk.", "Ja takk.", "God morgen!", "God kveld!", "Ha en fin dag!", "Ikke noe problem.", "Vi ses senere."),
        "Icelandic" to listOf("Hæ, hvað segirðu?", "Takk kærlega.", "Já, takk.", "Góðan daginn!", "Gott kvöld!", "Eigðu góðan dag!", "Ekkert mál.", "Sjáumst síðar."),
        "Finnish" to listOf("Hei, mitä kuuluu?", "Kiitos paljon.", "Kyllä, kiitos.", "Hyvää huomenta!", "Hyvää iltaa!", "Hyvää päivänjatkoa!", "Ei ongelmaa.", "Nähdään myöhemmin."),
        "Hungarian" to listOf("Szia, hogy vagy?", "Nagyon köszönöm.", "Igen, kérek.", "Jó reggelt!", "Jó estét!", "Szép napot!", "Semmi gond.", "Később találkozunk."),
        "Polish" to listOf("Cześć, jak się masz?", "Dziękuję bardzo.", "Tak, poproszę.", "Dzień dobry!", "Dobry wieczór!", "Miłego dnia!", "Nie ma problemu.", "Do zobaczenia później."),
        "Czech" to listOf("Ahoj, jak se máš?", "Moc děkuji.", "Ano, prosím.", "Dobré ráno!", "Dobrý večer!", "Hezký den!", "Žádný problém.", "Uvidíme se později."),
        "Slovak" to listOf("Ahoj, ako sa máš?", "Ďakujem veľmi pekne.", "Áno, prosím.", "Dobré ráno!", "Dobrý večer!", "Pekný deň!", "Žiadny problém.", "Uvidíme sa neskôr."),
        "Croatian" to listOf("Bok, kako si?", "Puno hvala.", "Da, molim.", "Dobro jutro!", "Dobra večer!", "Ugodan dan!", "Nema problema.", "Vidimo se kasnije."),
        "Bosnian" to listOf("Zdravo, kako si?", "Hvala puno.", "Da, molim.", "Dobro jutro!", "Dobro veče!", "Ugodan dan!", "Nema problema.", "Vidimo se kasnije."),
        "Serbian" to listOf("Здраво, како си?", "Хвала пуно.", "Да, молим.", "Добро јутро!", "Добро вече!", "Пријатан дан!", "Нема проблема.", "Видимо се касније."),
        "Bulgarian" to listOf("Здравей, как си?", "Много благодаря.", "Да, моля.", "Добро утро!", "Добър вечер!", "Приятен ден!", "Няма проблем.", "До по-късно."),
        "Russian" to listOf("Привет, как дела?", "Большое спасибо.", "Да, пожалуйста.", "Доброе утро!", "Добрый вечер!", "Хорошего дня!", "Без проблем.", "Увидимся позже."),
        "Ukrainian" to listOf("Привіт, як справи?", "Щиро дякую.", "Так, будь ласка.", "Доброго ранку!", "Добрий вечір!", "Гарного дня!", "Без проблем.", "Побачимося пізніше."),
        "Albanian" to listOf("Përshëndetje, si je?", "Faleminderit shumë.", "Po, të lutem.", "Mirëmëngjes!", "Mirëmbrëma!", "Ditë të mbarë!", "S'ka problem.", "Shihemi më vonë."),
        "Greek" to listOf("Γεια σου, τι κάνεις;", "Ευχαριστώ πολύ.", "Ναι, παρακαλώ.", "Καλημέρα!", "Καλησπέρα!", "Να έχεις μια όμορφη μέρα!", "Κανένα πρόβλημα.", "Τα λέμε αργότερα."),
        "Turkish" to listOf("Merhaba, nasılsın?", "Çok teşekkür ederim.", "Evet, lütfen.", "Günaydın!", "İyi akşamlar!", "İyi günler!", "Sorun değil.", "Sonra görüşürüz."),
        "Japanese" to listOf("こんにちは、お元気ですか？", "どうもありがとうございます。", "はい、お願いします。", "おはようございます！", "こんばんは！", "良い一日を！", "問題ありません。", "また後で。"),
        "Korean" to listOf("안녕하세요, 잘 지내세요?", "정말 감사합니다.", "네, 부탁합니다.", "좋은 아침이에요!", "좋은 저녁이에요!", "좋은 하루 보내세요!", "문제없어요.", "나중에 봐요."),
        "Latin" to listOf("Salve, quid agis?", "Gratias maximas tibi ago.", "Ita, quaeso.", "Bonum mane!", "Bonum vesperum!", null, null, null),
        "Esperanto" to listOf("Saluton, kiel vi fartas?", "Multan dankon.", "Jes, mi petas.", "Bonan matenon!", "Bonan vesperon!", "Havu bonan tagon!", "Ne estas problemo.", "Ĝis poste.")
    )

    /**
     * The shipped sentences for a coast in [targetLanguage] learned by someone who speaks [nativeLanguage],
     * or empty when either language isn't in the table (or they are the same language).
     */
    fun firstSentences(nativeLanguage: String, targetLanguage: String): List<ProposedSentence> {
        if (nativeLanguage == targetLanguage) return emptyList()
        val native = TRANSLATIONS[nativeLanguage] ?: return emptyList()
        val target = TRANSLATIONS[targetLanguage] ?: return emptyList()
        return native.zip(target).mapNotNull { (front, back) ->
            if (front == null || back == null) null else ProposedSentence(front, back, CATEGORY, EMOJI)
        }
    }

    /**
     * [suggestions] in the order a session offers them: as they were prepared, but with the shipped sentences
     * past the first [FIRST_SESSION] last, so they never hold up what was prepared for the learner's goal.
     */
    fun inOfferOrder(suggestions: List<SuggestedSentence>, nativeLanguage: String, targetLanguage: String): List<SuggestedSentence> {
        val extras = firstSentences(nativeLanguage, targetLanguage).drop(FIRST_SESSION).mapTo(HashSet()) { it.nativeText to it.targetText }
        return suggestions.sortedBy { (it.nativeText to it.targetText) in extras }
    }
}

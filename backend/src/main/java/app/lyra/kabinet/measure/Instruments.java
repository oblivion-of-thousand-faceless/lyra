package app.lyra.kabinet.measure;

import app.lyra.kabinet.common.ApiException;

import java.util.List;
import java.util.Map;

/**
 * Measures for measurement-based care. PHQ-9 and GAD-7 are public domain (Pfizer, 2010),
 * and the item texts are the official translations. ORS/SRS are not included: the licence for group
 * use is paid.
 *
 * PHQ-9 item 9 ("thoughts of death / self-harm") > 0 → the risk flag:
 * this is not a diagnosis but a signal for the therapist to look at the person today.
 */
public final class Instruments {
    private Instruments() {}

    public record Band(int from, int to, String key) {}

    public record Instrument(String code, Map<String, String> title, Map<String, String> intro,
                             List<Map<String, String>> items, List<Map<String, String>> options,
                             int optionsFrom, List<Band> bands, int riskItemIndex, int maxScore) {}

    private static final List<Map<String, String>> FREQ_OPTIONS = List.of(
            Map.of("uk", "Жодного разу", "en", "Not at all"),
            Map.of("uk", "Кілька днів", "en", "Several days"),
            Map.of("uk", "Більше половини днів", "en", "More than half the days"),
            Map.of("uk", "Майже щодня", "en", "Nearly every day"));

    public static final Instrument PHQ9 = new Instrument("phq9",
            Map.of("uk", "PHQ-9 — депресивні симптоми", "en", "PHQ-9 — depression symptoms"),
            Map.of("uk", "За останні 2 тижні як часто вас турбувало:", "en", "Over the last 2 weeks, how often have you been bothered by:"),
            List.of(
                    Map.of("uk", "Мало інтересу або задоволення від справ", "en", "Little interest or pleasure in doing things"),
                    Map.of("uk", "Пригнічений настрій, туга, безнадія", "en", "Feeling down, depressed, or hopeless"),
                    Map.of("uk", "Труднощі із засинанням, переривчастий сон або надмірний сон", "en", "Trouble falling or staying asleep, or sleeping too much"),
                    Map.of("uk", "Втома або брак енергії", "en", "Feeling tired or having little energy"),
                    Map.of("uk", "Поганий апетит або переїдання", "en", "Poor appetite or overeating"),
                    Map.of("uk", "Погане ставлення до себе — відчуття невдахи, що підвели себе чи родину", "en", "Feeling bad about yourself — or that you are a failure or have let yourself or your family down"),
                    Map.of("uk", "Труднощі із зосередженням — наприклад, на читанні чи перегляді телебачення", "en", "Trouble concentrating on things, such as reading the newspaper or watching television"),
                    Map.of("uk", "Сповільненість рухів чи мови, помітна іншим, або навпаки — непосидючість", "en", "Moving or speaking so slowly that other people could have noticed? Or the opposite — being so fidgety or restless"),
                    Map.of("uk", "Думки, що краще було б померти, або про заподіяння собі шкоди", "en", "Thoughts that you would be better off dead, or of hurting yourself in some way")),
            FREQ_OPTIONS, 0,
            List.of(new Band(0, 4, "minimal"), new Band(5, 9, "mild"), new Band(10, 14, "moderate"),
                    new Band(15, 19, "moderately_severe"), new Band(20, 27, "severe")),
            8, 27);

    public static final Instrument GAD7 = new Instrument("gad7",
            Map.of("uk", "GAD-7 — тривожні симптоми", "en", "GAD-7 — anxiety symptoms"),
            Map.of("uk", "За останні 2 тижні як часто вас турбувало:", "en", "Over the last 2 weeks, how often have you been bothered by:"),
            List.of(
                    Map.of("uk", "Нервозність, тривога або напруження", "en", "Feeling nervous, anxious, or on edge"),
                    Map.of("uk", "Неспроможність зупинити або контролювати хвилювання", "en", "Not being able to stop or control worrying"),
                    Map.of("uk", "Надмірне хвилювання через різні речі", "en", "Worrying too much about different things"),
                    Map.of("uk", "Труднощі з розслабленням", "en", "Trouble relaxing"),
                    Map.of("uk", "Така непосидючість, що важко всидіти на місці", "en", "Being so restless that it is hard to sit still"),
                    Map.of("uk", "Легко дратуєтесь або втрачаєте терпіння", "en", "Becoming easily annoyed or irritable"),
                    Map.of("uk", "Страх, ніби може статися щось жахливе", "en", "Feeling afraid, as if something awful might happen")),
            FREQ_OPTIONS, 0,
            List.of(new Band(0, 4, "minimal"), new Band(5, 9, "mild"), new Band(10, 14, "moderate"), new Band(15, 21, "severe")),
            -1, 21);

    /** Our own 0–10 wellbeing measure: quick, licence-free, for a weekly pulse check. */
    public static final Instrument WELLBEING = new Instrument("wellbeing",
            Map.of("uk", "Самопочуття 0–10", "en", "Wellbeing 0–10"),
            Map.of("uk", "Як ви загалом почувалися цього тижня?", "en", "How have you been feeling overall this week?"),
            List.of(Map.of("uk", "Від 0 (дуже погано) до 10 (чудово)", "en", "From 0 (very bad) to 10 (great)")),
            List.of(), 0,
            List.of(new Band(0, 3, "low"), new Band(4, 6, "medium"), new Band(7, 10, "high")),
            -1, 10);

    public static final List<Instrument> ALL = List.of(PHQ9, GAD7, WELLBEING);

    public static Instrument get(String code) {
        return ALL.stream().filter(i -> i.code().equals(code)).findFirst()
                .orElseThrow(() -> ApiException.unprocessable("unknown instrument"));
    }

    public record Scored(int score, String band, boolean risk) {}

    public static Scored score(Instrument i, List<Integer> answers) {
        if (answers == null || answers.size() != i.items().size()) {
            throw ApiException.unprocessable("expected " + i.items().size() + " answers");
        }
        int max = i.options().isEmpty() ? i.maxScore() : i.options().size() - 1;
        int total = 0;
        for (Integer a : answers) {
            if (a == null || a < 0 || a > max) throw ApiException.unprocessable("answer out of range");
            total += a;
        }
        String band = "";
        for (Band b : i.bands()) if (total >= b.from() && total <= b.to()) band = b.key();
        boolean risk = i.riskItemIndex() >= 0 && answers.get(i.riskItemIndex()) > 0;
        return new Scored(total, band, risk);
    }
}

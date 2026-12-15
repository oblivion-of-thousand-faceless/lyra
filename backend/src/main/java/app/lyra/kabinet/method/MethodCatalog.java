package app.lyra.kabinet.method;

import app.lyra.kabinet.common.Json;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/**
 * The starter catalogue of methods. Seeded once, keyed by code; rows that already exist are left alone,
 * because Taras may be editing them in the database (prices, texts) before access goes on sale.
 * The steps are recognised CBT and positive-psychology practices, written as tasks for the client.
 */
@Configuration
public class MethodCatalog {
    record Step(int day, String kind, String titleUk, String titleEn, String textUk, String textEn) {}
    record HabitSpec(String titleUk, String titleEn, String icon, int daysPerWeek) {}
    /**
     * `appCode` is the marker that a method is *delivered by a companion app* and never copied into
     * LYRA's own tables. It used to be set by an UPDATE in V10, which runs before this seeder: on a fresh
     * database the table is empty when the migration fires, the UPDATE matches nothing, and the marathon
     * is then inserted unmarked — so every new install copied its habits and steps and the client got the
     * marathon twice. It only looked right here, where V10 met an already-seeded row.
     */
    record Spec(String code, String kind, String titleUk, String titleEn, String summaryUk, String summaryEn, int days,
                int priceCents, String appCode, List<HabitSpec> habits, List<Step> steps) {}

    static List<Spec> specs() {
        // A method an app delivers carries no content of its own. It used to carry five habits and
        // eight steps, four of the five word-for-word the same as the rules in Atlas's own seed, in
        // two languages each, in two repositories — and nothing here ever ran them: `materialize`
        // refuses an app-delivered method, `forPortal` and `forClient` filter it out, and copying it
        // into a therapist's own method is refused too. Two copies of one marathon, one of them dead,
        // is how they drift: the words a client reads belong to whoever runs the programme.
        var kaizen = new Spec("kaizen21", "marathon", "Кайдзен-марафон", "Kaizen marathon",
                "21 день маленьких щоденних правил: пʼять щоденних звичок і вечірній звіт. Зміни через крок, який неможливо не зробити.",
                "21 days of tiny daily rules: five daily habits and an evening report. Change through a step too small to skip.",
                21, 49000, "polaris_atlas", List.of(), List.of());
        var thoughts = new Spec("thoughts7", "exercise", "Щоденник думок", "Thought record",
                "7 днів запису думок за моделлю КПТ: ситуація, думка, емоція, докази за і проти, альтернатива. Один запис на день.",
                "7 days of CBT thought records: situation, thought, emotion, evidence for and against, alternative. One entry a day.",
                7, 0, "", List.of(),
                List.of(
                    new Step(1, "journal", "Спіймати думку", "Catch the thought", "Запиши одну ситуацію дня, думку, яка виникла, і емоцію з силою 0–100.", "Write one situation from the day, the thought that came up and the emotion with 0–100 intensity."),
                    new Step(2, "journal", "Докази за", "Evidence for", "Зроби запис думок і додай: які факти підтверджують думку?", "Make a thought record and add: what facts support the thought?"),
                    new Step(3, "journal", "Докази проти", "Evidence against", "Зроби запис і додай: які факти суперечать думці? Що сказав би друг?", "Make a record and add: what facts contradict the thought? What would a friend say?"),
                    new Step(4, "journal", "Альтернатива", "Alternative", "Запиши думку й альтернативну, збалансовану думку. Переоціни емоцію 0–100.", "Write the thought and a balanced alternative. Re-rate the emotion 0–100."),
                    new Step(5, "journal", "Повторювана думка", "The recurring thought", "Чи є думка, яка повторювалась цього тижня? Зроби запис саме про неї.", "Is there a thought that kept coming back this week? Make a record about it."),
                    new Step(6, "journal", "Тіло", "The body", "У записі додай, що відчувало тіло в ситуації.", "In the record, add what the body felt in the situation."),
                    new Step(7, "journal", "Що помітив(ла)", "What I noticed", "Перечитай записи тижня. Які думки повторюються? Що взяти на сесію?", "Re-read the week. Which thoughts repeat? What to bring to the session?")));
        var gratitude = new Spec("three_good_things", "exercise", "Три добрі речі", "Three good things",
                "14 днів: щовечора три речі, які були добрими, і чому вони сталися. Вправа Селігмана, одна з найдосліджуваніших у позитивній психології.",
                "14 days: every evening, three things that went well and why. Seligman's exercise, one of the most studied in positive psychology.",
                14, 0, "", List.of(new HabitSpec("Три добрі речі увечері", "Three good things at night", "🌙", 7)),
                List.of(
                    new Step(1, "journal", "Три добрі речі", "Three good things", "Увечері запиши три речі, які сьогодні були добрими, — хоч дрібниці, — і чому вони сталися.", "In the evening write three things that went well today, however small, and why they happened."),
                    new Step(7, "journal", "Тиждень добрих речей", "A week of good things", "Перечитай записи. Що повторюється? Хто в них зʼявляється найчастіше?", "Re-read the entries. What repeats? Who shows up most often?"),
                    new Step(14, "journal", "Підсумок", "Wrap-up", "Чи стало легше помічати добре? Що з цього лишити після 14 днів?", "Has it become easier to notice the good? What to keep after 14 days?")));
        var activation = new Spec("activation14", "protocol", "Поведінкова активація", "Behavioural activation",
                "14 днів: планувати одну приємну або значущу дію на день і відмічати настрій до і після. Протокол при зниженому настрої.",
                "14 days: plan one pleasant or meaningful activity a day and rate mood before and after. A protocol for low mood.",
                14, 0, "", List.of(new HabitSpec("Одна запланована дія", "One planned activity", "☀️", 7)),
                List.of(
                    new Step(1, "homework", "Список дій", "Activity list", "Запиши 10 дій, які колись приносили задоволення або відчуття сенсу, від найлегшої до найважчої.", "Write 10 activities that used to bring pleasure or meaning, from easiest to hardest."),
                    new Step(2, "homework", "Перша дія", "First activity", "Обери найлегшу дію зі списку, признач їй час і зроби. Настрій до і після — 1–5.", "Pick the easiest one, give it a time slot and do it. Mood before and after, 1–5."),
                    new Step(5, "homework", "Дія з людьми", "Something with people", "Заплануй дію, де є інша людина, — навіть коротку розмову.", "Plan an activity that involves another person, even a short conversation."),
                    new Step(8, "homework", "Складніша дія", "A harder one", "Візьми дію з середини списку. Що допомогло почати?", "Take one from the middle of the list. What helped to start?"),
                    new Step(11, "homework", "Що уникаю", "What I avoid", "Запиши одну справу, якої уникаєш, і найменший її шматок на 10 хвилин.", "Write one thing you avoid and its smallest 10-minute piece."),
                    new Step(14, "homework", "Підсумок", "Wrap-up", "Які дії найбільше піднімали настрій? Як лишити їх у тижні?", "Which activities lifted mood most? How to keep them in the week?")));
        return List.of(kaizen, thoughts, gratitude, activation);
    }

    /**
     * The shipped catalogue, written on every start.
     *
     * Deliberately an upsert, not an insert-if-missing. It used to `continue` past a row that already
     * existed, which meant a correction here reached only databases that had never been seeded — a wrong
     * title, a wrong step, a clinical overclaim, permanent for every therapist who had already started,
     * with no migration path. This file is the source of the catalogue, so it writes the catalogue. A
     * therapist's own methods and their copies carry a `therapist_id` and are never touched: the lookup
     * below is `…AndTherapistIdIsNull`.
     */
    @Bean
    ApplicationRunner seedMethods(MethodRepository repo, Json json) {
        return args -> {
            for (Spec s : specs()) {
                var m = repo.findByCodeAndTherapistIdIsNull(s.code()).orElseGet(Method::new);
                m.setCode(s.code()); m.setKind(s.kind()); m.setAppCode(s.appCode());
                m.setTitleUk(s.titleUk()); m.setTitleEn(s.titleEn());
                m.setSummaryUk(s.summaryUk()); m.setSummaryEn(s.summaryEn());
                m.setDays(s.days()); m.setPriceCents(s.priceCents()); m.setAuthor("LYRA");
                m.setContent(json.write(Map.of(
                        "habits", s.habits().stream().map(h -> Map.of("title_uk", h.titleUk(), "title_en", h.titleEn(), "icon", h.icon(), "days_per_week", h.daysPerWeek())).toList(),
                        "steps", s.steps().stream().map(st -> Map.of("day", st.day(), "kind", st.kind(), "title_uk", st.titleUk(), "title_en", st.titleEn(), "text_uk", st.textUk(), "text_en", st.textEn())).toList())));
                repo.save(m);
            }
        };
    }
}

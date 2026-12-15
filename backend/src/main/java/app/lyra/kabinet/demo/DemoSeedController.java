package app.lyra.kabinet.demo;

import app.lyra.kabinet.appointment.Appointment;
import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.checkin.Checkin;
import app.lyra.kabinet.checkin.CheckinRepository;
import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.RegionLookup;
import app.lyra.kabinet.feed.NewsItem;
import app.lyra.kabinet.feed.NewsItemRepository;
import app.lyra.kabinet.feed.RegionEvent;
import app.lyra.kabinet.feed.RegionEventRepository;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.goal.Goal;
import app.lyra.kabinet.goal.GoalRepository;
import app.lyra.kabinet.goal.GoalUpdate;
import app.lyra.kabinet.goal.GoalUpdateRepository;
import app.lyra.kabinet.journal.JournalEntry;
import app.lyra.kabinet.journal.JournalRepository;
import app.lyra.kabinet.safety.SafetyPlan;
import app.lyra.kabinet.safety.SafetyPlanRepository;
import app.lyra.kabinet.homework.Homework;
import app.lyra.kabinet.homework.HomeworkRepository;
import app.lyra.kabinet.intake.Intake;
import app.lyra.kabinet.intake.IntakeRepository;
import app.lyra.kabinet.measure.Measure;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.measure.MeasureService;
import app.lyra.kabinet.note.Note;
import app.lyra.kabinet.note.NoteRepository;
import app.lyra.kabinet.session.HeuristicProtocol;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.session.TherapySession;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import app.lyra.kabinet.demo.DemoContent.Entry;
import app.lyra.kabinet.demo.DemoContent.Person;

import static app.lyra.kabinet.demo.DemoContent.thought;

/**
 * Demo data for an empty practice: 8 clients with a realistic history —
 * sessions, notes, homework, goals, measures, check-ins and appointments a week ahead.
 * It only runs while there are no clients yet: it cannot accidentally mix with real data.
 */
@RestController
@Transactional
public class DemoSeedController {
    private static final List<Person> PEOPLE = List.of(
            new Person("Оксана", "mindly", "active", "[\"тривога\",\"КПТ\"]", "Панічні атаки, страх метро", "", "Полтава"),
            new Person("Андрій", "in_person", "active", "[\"вигорання\"]", "Вигорання на роботі, безсоння", "low", "Харків"),
            new Person("Марія", "skype", "active", "[\"стосунки\"]", "Конфлікти з партнером", "", "Львів"),
            new Person("Ніна", "mindly", "active", "[\"депресія\",\"КПТ\"]", "Пригнічений настрій після переїзду", "medium", "Київ"),
            new Person("Ігор", "in_person", "paused", "[\"горе\"]", "Втрата батька", "", "Одеса"),
            new Person("Соломія", "skype", "active", "[\"самооцінка\"]", "Самокритика, перфекціонізм", "", "Івано-Франківськ"),
            new Person("Денис", "mindly", "active", "[\"тривога\"]", "Соціальна тривога", "", "Харків"),
            new Person("Олена", "other", "finished", "[]", "Адаптація після розлучення", "", "Дніпро"));

    /**
     * Session notes, one set per person, in the order the sessions happened.
     *
     * Three notes shared by everybody meant a search for «метро» answered with ten identical snippets
     * across ten different people, and the showcase read as one therapy copied eight times. Each set
     * follows that person's own presenting problem from the card above, and moves.
     */
    /** One entry per person, in their own words about their own work. */
    private static final List<Entry> JOURNAL = List.of(
            new Entry("Доїхала дві зупинки сама. На вході думала, що не витримаю, а на виході здивувалася, що все.", 4, List.of("метро", "страх")),
            new Entry("Сьогодні вийшло сказати «ні» на роботі і не картати себе потім. Дивне відчуття — ніби зробила щось заборонене, але добре.", 4, List.of("робота", "кордони")),
            new Entry("Попросила прямо, замість намікати. Він просто сказав «так». Стільки років я цього обходила.", 4, List.of("стосунки")),
            new Entry("Ранок важкий, але я вийшла. На хорі впізнали й привіталися — я весь день про це думала.", 3, List.of("настрій", "люди")),
            new Entry("Був на цвинтарі сам. Розказав йому про роботу, як колись. Дивно і легше.", 2, List.of("тато")),
            new Entry("Здала проєкт з першого разу. Голос усередині сказав «сирувато», і я вперше не послухалась.", 4, List.of("робота", "критик")),
            new Entry("Запитав колегу про її кота і ми говорили п'ятнадцять хвилин. Я жодного разу не подумав, як виглядаю.", 4, List.of("люди")),
            new Entry("Перечитала свої записи з осені. Та жінка не вставала з ліжка. Це була я.", 5, List.of("підсумок")));

    /** A thought record each, so the CBT screen is not the same five lines eight times. */
    private static final List<Map<String, Object>> THOUGHTS = List.of(
            thought("У вагоні стало душно", "Зараз знепритомнію і ніхто не допоможе", "паніка", 85,
                    "Раз майже втратила свідомість у черзі", "Жодного разу в метро цього не було; серце б'ється від страху, не від хвороби; я доїхала й пішла пішки",
                    "Це тривога, а не хвороба. Вона спадає, якщо не тікати", 40),
            thought("Керівник написав «зайди» без пояснень", "Мене звільнять", "тривога", 75,
                    "Минулого разу після такого була неприємна розмова", "За п'ять років не звільняли; проєкт здали вчасно; він так пише всім",
                    "Швидше за все, робоче питання. Дізнаюся за десять хвилин", 30),
            thought("Колега не відповіла на повідомлення пів дня", "Вона на мене злиться, я щось зробила не так", "тривога", 80,
                    "Вчора була сухою в розмові", "У неї сьогодні дедлайн; вона так само не відповідає іншим; минулого разу було те саме і виявилось нічого",
                    "Швидше за все, вона просто зайнята. Якщо щось не так — вона скаже, як і раніше", 35),
            thought("Прокинулась о шостій і не змогла заснути", "Так буде завжди, я ніколи не звикну до цього міста", "безнадія", 80,
                    "Три місяці нічого не змінюється", "Прогулянки допомагають до обіду; на хорі мене вже знають; місяць тому я не виходила взагалі",
                    "Ранки важкі, а дні різні. Змінюється повільно, але змінюється", 45),
            thought("Мама подзвонила і заплакала", "Я мушу бути сильним, інакше вона не витримає", "провина", 70,
                    "Після похорону я тримався і їй було легше", "Вона сама сказала, що хоче говорити про нього; коли я плакав, вона не розсипалася",
                    "Ми можемо сумувати разом. Це не забирає в неї сил", 40),
            thought("Побачила друкарську помилку у зданому звіті", "Усі побачать, що я несерйозна", "сором", 85,
                    "Колись керівник вказав на помилку при всіх", "Звіт прийняли; помилок не помітив ніхто; я сама знаходжу їх у чужих текстах і нічого про людей не думаю",
                    "Одна літера. Робота зроблена", 30),
            thought("Запросили на день народження, де буде десять людей", "Я стоятиму сам і всі це побачать", "тривога", 80,
                    "На корпоративі я справді простояв біля вікна", "На каві з колегами розмова йшла сама; я вмію питати; там будуть двоє, кого я знаю",
                    "Можу прийти, поговорити з тими, кого знаю, і піти, коли захочу", 35),
            thought("Побачила його з новою дружиною в місті", "Він рушив далі, а я застрягла", "сум", 65,
                    "Я досі згадую той рік", "Я працюю, бачуся з друзями, поїхала сама в Карпати; рік тому не виходила з дому",
                    "Ми рушили обоє, просто різними дорогами", 30));

    private static final List<List<String>> RAW = List.of(
            // Оксана — panic, the metro
            List.of("Говорили про напад паніки в метро у вівторок. Стан: тривожна, але спала краще.\nЗміни: вперше сама доїхала дві зупинки.\nГіпотеза: уникання підтримує страх.\nДалі: експозиція — три зупинки.\nДомашка: щоденник тривоги 3 рази на день\nдихання 4-7-8 перед сном",
                    "Розбирали, що саме лякає в метро: не поїзд, а думка «знепритомнію і ніхто не допоможе». Стан: рівніша.\nЗміни: доїхала три зупинки без дзвінка чоловікові.\nГіпотеза: катастрофізація тілесних відчуттів.\nДалі: спробувати годину пік.\nДомашка: записати, що насправді сталося після кожної поїздки",
                    "Перша поїздка в годину пік. Стан: пишається собою, втома.\nЗміни: тривога 7/10 на вході, 3/10 на виході — сама відстежила спад.\nГіпотеза: страх спадає без уникання, і вона це вперше побачила.\nДалі: закріпити, зменшити «рятівні» дії.\nДомашка: їздити без пляшки води в руці"),
            // Андрій — burnout, sleep
            List.of("Обговорювали конфлікт із керівником. Стан: втома, дратівливість.\nЗміни: взяв вихідний, менше перевіряє пошту ввечері.\nГіпотеза: межі на роботі як тема.\nДалі: сценарій розмови з керівником.\nДомашка: записати три ситуації, де сказав «так» замість «ні»",
                    "Розмова з керівником відбулася. Стан: полегшення, трохи провини.\nЗміни: домовився не писати після 19:00.\nГіпотеза: провина за власні межі — окрема тема.\nДалі: що означає «підвести команду».\nДомашка: вимкнути сповіщення пошти на телефоні",
                    "Сон: засинає на годину швидше. Стан: значно рівніший.\nЗміни: дві суботи поспіль без ноутбука.\nГіпотеза: відновлення залежить від передбачуваності, не від кількості годин.\nДалі: що робити з навантаженням у пікові тижні.\nДомашка: планувати один вечір на тиждень наперед"),
            // Марія — relationship, money
            List.of("Тема: сварка з партнером про гроші. Стан: спокійніша, ніж минулого разу.\nЗміни: спробувала «я-повідомлення».\nГіпотеза: страх покинення за контролем.\nДалі: спільна розмова про бюджет.\nДомашка: 10 хвилин розмови без телефонів щодня",
                    "Розмова про бюджет пройшла без сварки. Стан: здивована.\nЗміни: домовились про спільний рахунок на комуналку.\nГіпотеза: конфлікт був не про гроші, а про те, хто вирішує.\nДалі: як вона просить, а не натякає.\nДомашка: одне пряме прохання на день",
                    "Пряме прохання вперше — і воно спрацювало. Стан: тепло, трохи страшно.\nЗміни: попросила поїхати до її батьків разом.\nГіпотеза: натяки були способом не отримати відмову.\nДалі: що робити, коли відмовляють.\nДомашка: помітити, де ще натякає замість просити"),
            // Ніна — low mood after a move
            List.of("Переїзд: втратила коло спілкування. Стан: пригнічена, ранкова важкість.\nЗміни: вийшла на дві прогулянки за тиждень.\nГіпотеза: втрата рутини, не міста.\nДалі: відновити одну опору з минулого життя.\nДомашка: щоденна прогулянка 15 хвилин",
                    "Прогулянки щодня, окрім одного дня. Стан: трохи легше до обіду.\nЗміни: записалася на хор — уперше вийшла до людей.\nГіпотеза: активація працює швидше за розмову про настрій.\nДалі: друге заняття, щоб не лишилося одноразовим.\nДомашка: піти на друге заняття хору",
                    "Друге заняття було. Стан: настрій рівніший, ранки важкі досі.\nЗміни: познайомилась із двома людьми.\nГіпотеза: ранкова важкість тримається на сні, не на настрої.\nДалі: подивитися на розпорядок сну.\nДомашка: підйом об одній годині сім днів"),
            // Ігор — grief
            List.of("Перша річниця без батька наближається. Стан: тихий, багато мовчання.\nЗміни: вперше поїхав на цвинтар сам.\nГіпотеза: уникає спільних спогадів із матір'ю.\nДалі: як пройти річницю.\nДомашка: записати, що хотів би йому сказати",
                    "Прочитав написане вголос. Стан: сльози, потім полегшення.\nЗміни: подзвонив матері вперше за місяць.\nГіпотеза: горе ділиться, коли є з ким.\nДалі: спільний спогад із матір'ю.\nДомашка: одна розмова про батька з матір'ю"),
            // Соломія — self-criticism
            List.of("Тема: внутрішній критик перед здачею проєкту. Стан: напружена.\nЗміни: здала роботу, не переробивши всьоме.\nГіпотеза: перфекціонізм як захист від сорому.\nДалі: звідки цей голос.\nДомашка: записати фразу критика дослівно тричі",
                    "Записані фрази виявилися материними. Стан: сумно, ясно.\nЗміни: помітила голос у моменті й не послухалась.\nГіпотеза: критик засвоєний, не свій.\nДалі: що б сказала подрузі в тій самій ситуації.\nДомашка: відповідати критику однією фразою",
                    "Відповідає критику вголос, коли сама вдома. Стан: рівніша, з гумором.\nЗміни: здала другий проєкт без переробок.\nГіпотеза: сором слабшає, коли голос названий.\nДалі: перенести це на розмови з людьми.\nДомашка: одна «достатньо добра» справа на день"),
            // Денис — social anxiety
            List.of("Уникає зустрічей, де більше трьох людей. Стан: скутий, говорить коротко.\nЗміни: лишився на каві з колегами 10 хвилин.\nГіпотеза: увага всередину, не назовні.\nДалі: експозиція з фокусом на співрозмовникові.\nДомашка: одне запитання колезі щодня",
                    "Запитання працюють: розмова йде сама. Стан: помітно вільніший.\nЗміни: пішов на день народження й лишився годину.\nГіпотеза: тривога падає, коли увага на іншому.\nДалі: довші зустрічі.\nДомашка: лишитися на зустрічі на пів години довше, ніж хочеться"),
            // Олена — after a divorce (finished)
            List.of("Підсумкова зустріч. Стан: спокійна, з планом.\nЗміни: рік тому не виходила з дому, зараз працює і бачиться з друзями.\nГіпотеза: адаптація завершена, лишилася тема довіри.\nДалі: завершення роботи, план підтримки.\nДомашка: перечитати власні записи з осені",
                    "Говорили про те, що допомогло найбільше. Стан: вдячна, трохи сумно.\nЗміни: сама назвала ознаки, за якими помітить відкат.\nГіпотеза: має власні інструменти.\nДалі: завершуємо.\nДомашка: написати собі лист на важкий день"));

    private final CurrentTherapist current;
    private final ClientRepository clients;
    private final SessionRepository sessions;
    private final NoteRepository notes;
    private final HomeworkRepository homework;
    private final GoalRepository goals;
    private final GoalUpdateRepository goalUpdates;
    private final MeasureService measureService;
    private final MeasureRepository measures;
    private final CheckinRepository checkins;
    private final JournalRepository journal;
    private final SafetyPlanRepository safety;
    private final AppointmentRepository appointments;
    private final IntakeRepository intakes;
    private final RegionEventRepository regionEvents;
    private final NewsItemRepository newsItems;
    private final AppProperties.Feed cfg;
    private final Json json;
    private final DemoApps demoApps;
    private final app.lyra.kabinet.message.MessageRepository messages;

    public DemoSeedController(CurrentTherapist current, ClientRepository clients, SessionRepository sessions, NoteRepository notes,
                              HomeworkRepository homework, GoalRepository goals, GoalUpdateRepository goalUpdates,
                              MeasureService measureService, MeasureRepository measures, CheckinRepository checkins, AppointmentRepository appointments,
                              JournalRepository journal, SafetyPlanRepository safety,
                              IntakeRepository intakes, Json json,
                              RegionEventRepository regionEvents, NewsItemRepository newsItems,
                              DemoApps demoApps, app.lyra.kabinet.config.AppProperties props,
                              app.lyra.kabinet.message.MessageRepository messages) {
        this.messages = messages;
        this.current = current;
        this.clients = clients;
        this.sessions = sessions;
        this.notes = notes;
        this.homework = homework;
        this.goals = goals;
        this.goalUpdates = goalUpdates;
        this.measureService = measureService;
        this.measures = measures;
        this.checkins = checkins;
        this.journal = journal;
        this.safety = safety;
        this.appointments = appointments;
        this.intakes = intakes;
        this.regionEvents = regionEvents;
        this.newsItems = newsItems;
        this.cfg = props.feed();
        this.json = json;
        this.demoApps = demoApps;
    }

    /**
     * {@code lang} picks the set of fictional people: {@code uk} or {@code en}. Without it the practice
     * gets the language its therapist registered with.
     */
    @PostMapping("/api/demo/seed")
    Map<String, Object> seed(@RequestParam(required = false) String lang) {
        Long tid = current.id();
        if (!clients.findAllByTherapistIdAndArchivedAtIsNull(tid).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "cabinet is not empty");
        }
        // written down, because the news and the regional events this seeds live in tables shared by
        // every practice on the instance: whoever put them there is who may take them away
        var me = current.get();
        me.setDemoSeededAt(java.time.Instant.now());
        DemoContent dc = "en".equals(lang == null || lang.isBlank() ? me.getLang() : lang) ? DemoContent.EN : UK;
        Random rnd = new Random(42);
        ZoneId zone = ZoneId.of("Europe/Kyiv");
        LocalDate today = LocalDate.now(zone);
        int created = 0;
        for (int i = 0; i < dc.people().size(); i++) {
            Person p = dc.people().get(i);
            var c = new Client();
            c.setTherapistId(tid);
            c.setName(p.name());
            c.setChannel(p.channel());
            c.setStatus(p.status());
            c.setStartedOn(today.minusWeeks(6 + i * 3L));
            c.setTags(p.tags());
            c.setRiskLevel(p.risk());
            c.setCity(p.city());
            c.setCountryCode("UA");
            c.setRegionCode(RegionLookup.regionOf(p.city(), "UA"));
            c.setFeeDefault(new BigDecimal(p.channel().equals("mindly") ? dc.feeMarketplace() : dc.feeDirect()));
            c.setCurrency(dc.currency());
            c.setFrequency(dc.frequency());
            c = clients.save(c);
            created++;

            var intake = new Intake();
            intake.setTherapistId(tid);
            intake.setClientId(c.getId());
            intake.setRequest(p.request());
            intake.setExpectations(dc.expectations());
            intake.setRisks(p.risk().equals("medium") ? dc.intakeRisk() : "");
            intakes.save(intake);

            // memo: a small thought that must not be forgotten at the start of the appointment
            if (i < 3) {
                var memo = new Note();
                memo.setTherapistId(tid);
                memo.setClientId(c.getId());
                memo.setClientUuid(UUID.randomUUID().toString());
                memo.setKind("memo");
                memo.setText(dc.memos().get(i));
                memo.setCapturedAt(Instant.now().minus(Duration.ofDays(1 + i)));
                notes.save(memo);
            }

            // goals
            var g1 = goal(tid, c.getId(), dc.goalAnxiety());
            var g2 = goal(tid, c.getId(), dc.goalSleep());
            g2.setVisibleToClient(true); goals.save(g2);
            if (i % 2 == 0) {
                // the client's own goal from the portal + a self-assessment
                var own = goal(tid, c.getId(), i == 0 ? dc.ownGoalFirst() : dc.ownGoalOther());
                own.setCreatedBy("client"); own.setVisibleToClient(true); goals.save(own);
                var ou = new GoalUpdate(); ou.setGoalId(own.getId()); ou.setScore(4 + i % 3); ou.setNote(dc.ownGoalNote()); ou.setBy("client"); ou.setAt(Instant.now().minus(Duration.ofDays(3))); goalUpdates.save(ou);
            }

            // sessions: 4–6 weekly ones going backwards
            int n = 4 + rnd.nextInt(3);
            for (int k = n; k >= 1; k--) {
                var s = new TherapySession();
                s.setTherapistId(tid);
                s.setClientId(c.getId());
                s.setHeldOn(today.minusWeeks(k));
                s.setDurationMin(50);
                s.setFee(c.getFeeDefault());
                if (k > 1) s.setPaidAt(Instant.now().minus(Duration.ofDays(7L * k)));
                // this person's own notes, oldest first — not a shared pool that made every card read alike
                var theirs = dc.raw().get(i % dc.raw().size());
                String raw = theirs.get((n - k) % theirs.size());
                var structured = HeuristicProtocol.structure("protocol", raw);
                // for a third of the people the last session still has no note — that way the home screen shows "Sessions without a note"
                boolean unwritten = k == 1 && i % 3 == 0;
                s.setRawNotes(unwritten ? "" : raw);
                if (!unwritten) {
                    s.setProtocol(json.write(structured));
                    s.setProtocolGenerated(json.write(structured));
                    s.setProtocolSource("heuristic");
                }
                if (k == 1 && p.risk().equals("medium")) { s.setRiskLevel("medium"); s.setRiskNote(dc.sessionRiskNote()); }
                if (k > 1) s.setPaidAmount(c.getFeeDefault());
                s = sessions.save(s);
                // The meeting that session was. Without it nobody in the demo had ever met: the calendar
                // behind today was empty, and so was the client's own path of past sessions.
                var met = new Appointment();
                met.setTherapistId(tid); met.setClientId(c.getId()); met.setSessionId(s.getId());
                met.setStartsAt(today.minusDays(7L * k).atTime(9 + i % 9, 0).atZone(zone).toInstant());
                met.setEndsAt(met.getStartsAt().plus(Duration.ofMinutes(50)));
                met.setKind(p.channel().equals("in_person") ? "in_person" : "online");
                met.setStatus("held");
                appointments.save(met);
                var u1 = new GoalUpdate(); u1.setGoalId(g1.getId()); u1.setSessionId(s.getId()); u1.setScore(Math.min(9, 2 + (n - k) * 2 - (k % 2))); u1.setAt(Instant.now().minus(Duration.ofDays(7L * k))); goalUpdates.save(u1);
                var u2 = new GoalUpdate(); u2.setGoalId(g2.getId()); u2.setSessionId(s.getId()); u2.setScore(Math.min(8, 1 + (n - k) * 2)); u2.setAt(Instant.now().minus(Duration.ofDays(7L * k))); goalUpdates.save(u2);
                if (k <= 2) {
                    for (String line : structured.getOrDefault("homework_draft", "").split("\\R")) {
                        if (line.isBlank()) continue;
                        var h = new Homework();
                        h.setTherapistId(tid); h.setClientId(c.getId()); h.setSessionId(s.getId());
                        h.setText(line.strip()); h.setDueOn(k == 1 ? today.plusDays(5) : today.minusWeeks(k).plusDays(6));
                        if (k == 2 || rnd.nextBoolean()) { h.setDoneAt(Instant.now().minus(Duration.ofDays(2))); h.setDoneBy("client"); h.setReflection(dc.homeworkReflection()); h.setReflectedAt(h.getDoneAt()); }
                        homework.save(h);
                    }
                }
            }
            // measures: PHQ-9 and GAD-7 twice
            for (int k = 2; k >= 1; k--) {
                int base = p.risk().isEmpty() ? 6 : 12;
                var m1 = measureService.fill(measureService.request(tid, c, "phq9"), answers(9, base - (2 - k) * 3, rnd, p.risk().equals("medium") && k == 1), "client");
                m1.setFilledAt(Instant.now().minus(Duration.ofDays(7L * k * 2 - 1)));
                measures.save(m1);
                var m2 = measureService.fill(measureService.request(tid, c, "gad7"), answers(7, base - (2 - k) * 2, rnd, false), "client");
                m2.setFilledAt(Instant.now().minus(Duration.ofDays(7L * k * 2 - 1)));
                measures.save(m2);
            }
            if (i < 3) measureService.request(tid, c, "wellbeing");  // waits to be filled in from the portal
            // check-ins over the last 14 days
            for (int d = 14; d >= 1; d -= 1 + rnd.nextInt(2)) {
                var ch = new Checkin();
                ch.setTherapistId(tid); ch.setClientId(c.getId());
                ch.setMood(2 + rnd.nextInt(3) + (d < 5 ? 1 : 0));
                ch.setNote(d % 3 == 0 ? dc.checkinNote() : "");
                ch.setTags(json.write(d % 3 == 0 ? dc.checkinTagsWork() : d % 2 == 0 ? dc.checkinTagsRest() : dc.checkinTagsFriends()));
                ch.setAt(Instant.now().minus(Duration.ofDays(d)));
                checkins.save(ch);
            }
            // No habits of LYRA's own. Habits, the marathon and goals are the method app's; the portal has no
            // tracker, so the two seeded here were rows only the therapist could see — a month of ticks
            // nobody had made, on a card that said the client was doing them.
            // journal: a free-form entry and a CBT thought record; one of them is private (the therapist does not see it)
            if (!p.status().equals("finished")) {
                // this person's own words. One sentence shared by everybody made seven clients write the
                // identical entry, which is the first thing a search or a second card shows you.
                var own = dc.journal().get(i % dc.journal().size());
                entry(tid, c.getId(), "journal", own.text(), own.mood(), own.tags(), null, false, 2);
                entry(tid, c.getId(), "thought", "", 3, own.tags(), dc.thoughts().get(i % dc.thoughts().size()), false, 1);
                if (i == 1) entry(tid, c.getId(), "journal", dc.privateEntry(), 2, List.of(), null, true, 1);
                if (i == 0) entry(tid, c.getId(), "gratitude", dc.gratitude(), 4, dc.gratitudeTags(), null, false, 0);
                // The weeks before that. A journal with two entries in it draws an empty calendar, no
                // rhythm down the page and nothing from «a month ago» — every part of the screen that
                // shows what keeping one *gives* a person stayed blank in the demo. Runs and gaps, like
                // a real one: nobody writes daily, and nobody's gaps are evenly spaced.
                // sixteen days for sixteen lines: nobody writes the same sentence twice in two months
                int[] back = {4, 5, 6, 9, 12, 13, 14, 19, 23, 24, 27, 30, 31, 34, 38, 45};
                for (int k = 0; k < back.length; k++) {
                    if ((k + i) % 5 == 4) continue;                       // each person skips different days
                    var line = dc.earlier().get((k + i * 3) % dc.earlier().size());
                    // three things set apart by a dot are «три добрі речі»; everything else is an ordinary entry
                    entry(tid, c.getId(), line.contains(" · ") ? "gratitude" : "journal", line, 2 + (k + i) % 3, List.of(), null, false, back[k]);
                }
            }
            // A conversation, for the first few. It was empty for everybody, so the one screen that shows
            // there is a person on the other side opened on a blank card — in the practice and in the portal.
            // The last line is the therapist's and unread, except for the first client, where the client
            // wrote last: the inbox and the portal's badge both have something true to show.
            if (!p.status().equals("finished") && i < 4) {
                var talk = dc.talk();
                int said = i == 0 ? talk.size() - 1 : talk.size();
                for (int k = 0; k < said; k++) {
                    var m = new app.lyra.kabinet.message.Message();
                    m.setTherapistId(tid); m.setClientId(c.getId()); m.setSender(talk.get(k).get(0)); m.setBody(talk.get(k).get(1));
                    m.setSentAt(Instant.now().minus(Duration.ofHours(Long.parseLong(talk.get(k).get(2)) + i * 3L)));
                    if (k < said - 1) m.setReadAt(m.getSentAt().plus(Duration.ofMinutes(40)));
                    messages.save(m);
                }
            }
            // a safety plan — for the client at risk
            if (!p.risk().isEmpty()) {
                var sp = new SafetyPlan();
                sp.setTherapistId(tid); sp.setClientId(c.getId());
                sp.setSections(json.write(dc.safetyPlan()));
                safety.save(sp);
            }
            // appointments for the coming week
            if (!p.status().equals("finished")) {
                var a = new Appointment();
                a.setTherapistId(tid); a.setClientId(c.getId());
                // the first two are today at 10:00 and 14:00 (so the day screen is not empty in the demo), the rest spread over the week
                LocalDateTime when = i == 0 ? today.atTime(10, 0) : i == 1 ? today.atTime(14, 0) : today.plusDays(1 + (i % 5)).atTime(10 + (i % 4) * 2, 0);
                a.setStartsAt(when.atZone(zone).toInstant());
                a.setEndsAt(a.getStartsAt().plus(Duration.ofMinutes(50)));
                a.setKind(p.channel().equals("in_person") ? "in_person" : "online");
                appointments.save(a);
                // and the three weeks after it: somebody who comes weekly has a month of meetings ahead,
                // and a schedule with one row in it cannot show what the schedule screen is for
                for (int w = 1; w <= 3; w++) {
                    var later = new Appointment();
                    later.setTherapistId(tid); later.setClientId(c.getId());
                    later.setStartsAt(when.plusWeeks(w).atZone(zone).toInstant());
                    later.setEndsAt(later.getStartsAt().plus(Duration.ofMinutes(50)));
                    later.setKind(a.getKind());
                    appointments.save(later);
                }
            }
        }
        // unattached thoughts
        for (String t : dc.looseNotes()) {
            var n = new Note();
            n.setTherapistId(tid); n.setClientUuid(UUID.randomUUID().toString()); n.setText(t);
            n.setCapturedAt(Instant.now().minus(Duration.ofHours(rnd.nextInt(48))));
            notes.save(n);
        }
        seedFeed(dc);
        // the companion app last, and only once these rows exist for everybody else: it lives in
        // another process and the connection it writes points at a client this transaction has not
        // committed yet
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCommit() { demoApps.connect(tid); }
                });
        return Map.of("clients", created);
    }

    /**
     * The feed in the demo. Without keys for the external sources it would be empty, and what has to be
     * shown is exactly what it was built for: an event in the client's region and news from the profession.
     *
     * `region_events` and `news_items` are shared by the whole application, so the demo is a guest here:
     * it inserts nothing if a real source is configured, marks its own rows (`source=demo`,
     * the `demo` tag) and is cleaned up together with the demo account. The event is seeded already finished —
     * it falls inside the rule's 12-hour window, but will drop out of it on its own.
     */
    private void seedFeed(DemoContent dc) {
        if (!cfg.alerts() && regionEvents.count() == 0) {
            var e = new RegionEvent();
            e.setSource("demo");
            e.setExternalId("demo-air-raid");
            e.setRegionCode("UA-63");           // Kharkiv region: that is where Андрій and Денис live
            e.setCountryCode("UA");
            e.setKind("air_raid");
            e.setTitle(dc.regionTitle());
            e.setSeverity("high");
            e.setStartedAt(Instant.now().minus(Duration.ofHours(2)));
            e.setEndedAt(Instant.now().minus(Duration.ofHours(1)));
            regionEvents.save(e);
        }
        // the real digest arrives at six in the morning; replacing it with made-up news is not allowed
        if (cfg.newsEnabled() && !cfg.sources().isEmpty()) return;
        if (newsItems.count() > 0) return;
        record Item(String source, String url, String title, String uk, String en) {}
        var picks = List.of(
                new Item("Cochrane Evidence", "https://www.cochrane.org/evidence/CD013495-demo",
                        "Cognitive behavioural therapy for anxiety in adults",
                        "Огляд 41 дослідження: КПТ зменшує симптоми тривоги в дорослих сильніше за список очікування. Певність доказів помірна.",
                        "A review of 41 trials: CBT reduces anxiety symptoms in adults more than waitlist. Certainty of evidence is moderate."),
                new Item(dc.localNewsSource(), "https://npa-ua.org/news/demo-supervision",
                        dc.localNewsTitle(),
                        "Асоціація оновила рекомендації: мінімум одна групова супервізія на місяць для практиків із навантаженням понад 15 клієнтів.",
                        "The association updated its guidance: at least one group supervision per month for practitioners with more than 15 clients."),
                new Item("JAMA Psychiatry", "https://jamanetwork.com/journals/jamapsychiatry/demo",
                        "Randomized trial of brief behavioural activation for depression",
                        "Рандомізоване дослідження: коротка поведінкова активація з восьми сесій дала таке саме зниження балів депресії, як шістнадцять сесій КПТ.",
                        "Randomized trial: eight sessions of brief behavioural activation matched sixteen sessions of CBT on depression scores."));
        int score = 90;
        for (Item p : picks) {
            var n = new NewsItem();
            n.setSource(p.source());
            n.setUrl(p.url());
            n.setTitle(p.title());
            n.setSummaryUk(p.uk());
            n.setSummaryEn(p.en());
            n.setPublishedAt(Instant.now().minus(Duration.ofDays(1)));
            n.setTags(json.write(List.of(p.source().equals(dc.localNewsSource()) ? dc.localNewsTag() : "en", "demo")));
            n.setScore(score);
            n.setPickedOn(LocalDate.now(ZoneId.of("Europe/Kyiv")));
            newsItems.save(n);
            score -= 10;
        }
    }


    /**
     * What a journal sounds like between sessions: short, uneven, mostly about ordinary days. Written
     * without a gendered past tense, because the same lines are shared by every demo client.
     */
    private static final List<String> EARLIER = List.of(
            "Прогулянка після роботи, хоча не хотілося. Назад — повільніше, і це було приємно.",
            "Погана ніч. Зранку все здавалося гіршим, ніж було насправді. До обіду відпустило.",
            "Дзвінок мамі без приводу. Двадцять хвилин розмови і жодної сварки.",
            "Тепла ванна · дощ за вікном · ніхто нічого не чекав від мене до ранку",
            "На нараді вдалося сказати, що не встигаю. Нічого страшного не сталося. Досі дивуюсь.",
            "Цілий день крутилась та сама думка. На папері вона виглядає меншою.",
            "Сьогодні нічого особливого. Просто рівний день, і це теж новина.",
            "Знову відкладений дзвінок лікарю. Завтра зранку, перш ніж відкрию пошту.",
            "Смачний сніданок · дорогою на роботу — перше жовте листя · подяка від колеги",
            "Після сесії було важко, але якось чисто. Наче прибрано в кімнаті, де давно не прибирали.",
            "Зранку вже не тягнуся до телефона одразу. Не знаю, коли це сталося.",
            "Сварка з сестрою. Вперше без трьох повідомлень поспіль — вийшло почекати до вечора.",
            "Вечеря під музику. Ловлю себе на тому, що наспівую.",
            "Важкий день. Дихальна вправа двічі — вдруге справді допомогло.",
            "Сусідський кіт на підвіконні · ранній автобус без поспіху · вечір без новин",
            "Перечитую записи за минулий місяць. Тоді здавалося, що так буде завжди.");

    private void entry(Long tid, Long cid, String kind, String text, Integer mood, List<String> tags, Map<String, Object> fields, boolean priv, int daysAgo) {
        var e = new JournalEntry();
        e.setTherapistId(tid); e.setClientId(cid); e.setKind(kind); e.setText(text); e.setMood(mood);
        e.setTags(json.write(tags)); e.setFields(fields == null ? null : json.write(fields)); e.setPrivateEntry(priv);
        e.setAt(Instant.now().minus(Duration.ofDays(daysAgo)).minus(Duration.ofHours(3)));
        journal.save(e);
    }

    private Goal goal(Long tid, Long cid, String title) {
        var g = new Goal();
        g.setTherapistId(tid); g.setClientId(cid); g.setTitle(title);
        return goals.save(g);
    }

    private static List<Integer> answers(int items, int target, Random rnd, boolean riskItem) {
        var out = new java.util.ArrayList<Integer>();
        int left = Math.max(0, target);
        for (int i = 0; i < items; i++) {
            int v = Math.min(3, Math.max(0, left / (items - i) + (rnd.nextInt(3) - 1)));
            out.add(v);
            left -= v;
        }
        // the risk item (the last one) is only set deliberately: otherwise the whole demo group would be "high risk"
        out.set(items - 1, riskItem ? 1 : 0);
        return out;
    }

    /** The Ukrainian practice: the constants above plus the lines the seeder used to carry inline. */
    private static final DemoContent UK = new DemoContent(
            "uk", "UAH", "1100", "1500", "раз на тиждень",
            PEOPLE, RAW, JOURNAL, THOUGHTS, EARLIER,
            "Менше тривоги, більше контролю над реакціями",
            "Епізоди пригніченості; суїцидальних думок не називає",
            List.of("спитати про день народження сестри", "перевірити, чи вийшло говорити з керівником",
                    "нагадати про перерву на два тижні у травні"),
            "Знизити тривогу в повсякденних ситуаціях",
            "Відновити режим сну",
            "Гуляти щодня хоча б 20 хвилин",
            "Дзвонити мамі раз на тиждень без сварки",
            "Стало трохи легше",
            "Знижений настрій, без плану самопошкодження",
            "Вийшло 4 дні з 7, найважче — увечері",
            "Важкий день на роботі",
            List.of("робота", "втома"),
            List.of("сон", "прогулянка"),
            List.of("друзі"),
            "Це тільки для мене.",
            "Сонце зранку · кава з подругою · дочитала книжку",
            List.of("друзі"),
            List.of(
                    List.of("client", "Добрий день. Вправа з диханням учора не пішла — збиваюсь на третьому колі.", "150"),
                    List.of("therapist", "Це нормально на початку. Спробуйте коротше: два кола замість чотирьох, і рахуйте вголос.", "146"),
                    List.of("client", "Спробую сьогодні ввечері.", "145"),
                    List.of("client", "Вийшло! Два кола — і справді легше.", "120"),
                    List.of("therapist", "Радію. Принесіть це на сесію — подивимось, що саме допомогло.", "98"),
                    List.of("therapist", "Нагадую про опитувальник перед зустріччю, це п'ять хвилин.", "26")),
            ukPlan(),
            List.of("Спитати Оксану про сон і кордони з мамою", "Ідея: групова зустріч для тривожних клієнтів", "Перечитати про поведінкову активацію"),
            "Харківська область",
            "НПА",
            "Оновлені рекомендації щодо супервізії практикуючих психологів",
            "uk");

    private static Map<String, Object> ukPlan() {
        var sec = new java.util.LinkedHashMap<String, Object>();
        sec.put("warning_signs", "Не хочу вставати зранку, скасовую плани з друзями, думки «нічого не зміниться»");
        sec.put("coping", "Вийти на вулицю на 10 хвилин; дихання 4-7-8; гарячий душ; плейлист «спокій»");
        sec.put("people", "Оля (подруга) — можна просто посидіти разом; брат Андрій");
        sec.put("places", "Кавʼярня на розі, парк біля дому, бібліотека");
        sec.put("professionals", "Терапевт — написати в Telegram; сімейна лікарка");
        sec.put("environment", "Ліки тримати у брата; не пити алкоголь на самоті");
        sec.put("reasons", "Пес Бублик, мандрівка до Львова восени, мама");
        return sec;
    }
}

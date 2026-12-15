package app.lyra.kabinet.demo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the demo seed says, in one language.
 *
 * <p>The seeder decides the shape of a practice (how many sessions, which ones lack a note, who has a
 * safety plan); this record holds the words. User content is never translated in code, so the English
 * practice is not a translation of the Ukrainian one: it is a second set of fictional people, written in
 * English from the start, for an English-speaking cabinet and for screenshots a reader of the README can
 * follow. The Ukrainian set lives in {@link DemoSeedController}, where it has always been.
 */
record DemoContent(
        String lang,
        String currency,
        String feeMarketplace,
        String feeDirect,
        String frequency,
        List<Person> people,
        List<List<String>> raw,
        List<Entry> journal,
        List<Map<String, Object>> thoughts,
        List<String> earlier,
        String expectations,
        String intakeRisk,
        List<String> memos,
        String goalAnxiety,
        String goalSleep,
        String ownGoalFirst,
        String ownGoalOther,
        String ownGoalNote,
        String sessionRiskNote,
        String homeworkReflection,
        String checkinNote,
        List<String> checkinTagsWork,
        List<String> checkinTagsRest,
        List<String> checkinTagsFriends,
        String privateEntry,
        String gratitude,
        List<String> gratitudeTags,
        List<List<String>> talk,
        Map<String, Object> safetyPlan,
        List<String> looseNotes,
        String regionTitle,
        String localNewsSource,
        String localNewsTitle,
        String localNewsTag) {

    record Person(String name, String channel, String status, String tags, String request, String risk, String city) {}

    record Entry(String text, int mood, List<String> tags) {}

    static Map<String, Object> thought(String situation, String thought, String emotion, int intensity,
                                       String forIt, String against, String alternative, int after) {
        var f = new LinkedHashMap<String, Object>();
        f.put("situation", situation); f.put("thought", thought); f.put("emotion", emotion);
        f.put("intensity", intensity); f.put("evidence_for", forIt); f.put("evidence_against", against);
        f.put("alternative", alternative); f.put("intensity_after", after);
        return f;
    }

    private static Map<String, Object> plan(String... kv) {
        var m = new LinkedHashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    /**
     * The English practice. Eight fictional people, the same arcs as the Ukrainian set (panic on public
     * transport, burnout, a couple's conflict, low mood after a move, grief, self-criticism, social
     * anxiety, a finished case), with cities the region lookup knows in Latin script so the regional
     * alert in the feed still lands on two of them.
     */
    static final DemoContent EN = new DemoContent(
            "en", "USD", "90", "120", "weekly",
            List.of(
                    new Person("Olivia", "mindly", "active", "[\"anxiety\",\"CBT\"]", "Panic attacks, fear of the metro", "", "Kyiv"),
                    new Person("Andrew", "in_person", "active", "[\"burnout\"]", "Burnout at work, insomnia", "low", "Kharkiv"),
                    new Person("Maria", "skype", "active", "[\"relationships\"]", "Conflicts with partner", "", "Lviv"),
                    new Person("Nina", "mindly", "active", "[\"depression\",\"CBT\"]", "Low mood after relocation", "medium", "Kyiv"),
                    new Person("Ethan", "in_person", "paused", "[\"grief\"]", "Loss of his father", "", "Odesa"),
                    new Person("Sophie", "skype", "active", "[\"self-esteem\"]", "Self-criticism, perfectionism", "", "Lviv"),
                    new Person("Daniel", "mindly", "active", "[\"anxiety\"]", "Social anxiety", "", "Kharkiv"),
                    new Person("Helen", "other", "finished", "[]", "Adjusting after a divorce", "", "Dnipro")),
            List.of(
                    // Olivia: panic, the metro
                    List.of("Talked about Tuesday's panic attack on the metro. State: anxious, but sleeping better.\nChanges: rode two stops alone for the first time.\nHypothesis: avoidance keeps the fear alive.\nNext: exposure, three stops.\nHomework: anxiety diary three times a day\nHomework: 4-7-8 breathing before bed",
                            "Unpacked what exactly is frightening on the metro: not the train, but the thought that she will faint and nobody will help. State: steadier.\nChanges: rode three stops without calling her husband.\nHypothesis: catastrophising body sensations.\nNext: try the rush hour.\nHomework: after each ride, write down what actually happened",
                            "First ride at rush hour. State: proud of herself, tired.\nChanges: anxiety 7/10 getting on, 3/10 getting off, and she tracked the drop herself.\nHypothesis: fear fades without avoidance, and she saw it for the first time.\nNext: consolidate, reduce safety behaviours.\nHomework: ride without holding a water bottle"),
                    // Andrew: burnout, sleep
                    List.of("Discussed the conflict with his manager. State: tired, irritable.\nChanges: took a day off, checks email less in the evening.\nHypothesis: boundaries at work are the theme.\nNext: script the conversation with the manager.\nHomework: note three situations where he said yes instead of no",
                            "The conversation with the manager happened. State: relief, a little guilt.\nChanges: agreed not to message after 7 pm.\nHypothesis: guilt about his own boundaries is a separate theme.\nNext: what letting the team down actually means.\nHomework: turn off email notifications on the phone",
                            "Sleep: falls asleep an hour sooner. State: much steadier.\nChanges: two Saturdays in a row without the laptop.\nHypothesis: recovery depends on predictability, not on the number of hours.\nNext: what to do with workload in peak weeks.\nHomework: plan one evening a week in advance"),
                    // Maria: relationship, money
                    List.of("Topic: an argument with her partner about money. State: calmer than last time.\nChanges: tried I-statements.\nHypothesis: fear of abandonment behind the need for control.\nNext: a joint conversation about the budget.\nHomework: 10 minutes of conversation without phones every day",
                            "The budget conversation went without a fight. State: surprised.\nChanges: they agreed on a shared account for the bills.\nHypothesis: the conflict was not about money but about who decides.\nNext: how she asks rather than hints.\nHomework: one direct request a day",
                            "A direct request for the first time, and it worked. State: warm, a little scared.\nChanges: asked him to visit her parents together.\nHypothesis: hints were a way of never hearing no.\nNext: what to do when the answer is no.\nHomework: notice where else she hints instead of asking"),
                    // Nina: low mood after a move
                    List.of("The move cost her her circle of friends. State: low, heavy mornings.\nChanges: went for two walks this week.\nHypothesis: a loss of routine, not of the city.\nNext: restore one anchor from her old life.\nHomework: a 15-minute walk every day",
                            "Walked every day but one. State: a little lighter before noon.\nChanges: joined a choir, the first time out among people.\nHypothesis: activation works faster than talking about mood.\nNext: a second rehearsal, so it does not stay a one-off.\nHomework: go to the second choir rehearsal",
                            "The second rehearsal happened. State: mood steadier, mornings still heavy.\nChanges: met two people.\nHypothesis: the morning heaviness rests on sleep, not on mood.\nNext: look at the sleep schedule.\nHomework: get up at the same hour seven days in a row"),
                    // Ethan: grief
                    List.of("The first anniversary without his father is coming. State: quiet, long silences.\nChanges: went to the cemetery alone for the first time.\nHypothesis: avoids shared memories with his mother.\nNext: how to get through the anniversary.\nHomework: write down what he would like to tell him",
                            "Read what he wrote out loud. State: tears, then relief.\nChanges: called his mother for the first time in a month.\nHypothesis: grief is shared when there is someone to share it with.\nNext: a shared memory with his mother.\nHomework: one conversation about his father with his mother"),
                    // Sophie: self-criticism
                    List.of("Topic: the inner critic before a project deadline. State: tense.\nChanges: handed in the work without redoing it a seventh time.\nHypothesis: perfectionism as a defence against shame.\nNext: where this voice comes from.\nHomework: write down the critic's words verbatim three times",
                            "The written phrases turned out to be her mother's. State: sad, clear.\nChanges: noticed the voice in the moment and did not obey.\nHypothesis: the critic is absorbed, not her own.\nNext: what she would say to a friend in the same situation.\nHomework: answer the critic with one sentence",
                            "Answers the critic out loud when alone at home. State: steadier, with humour.\nChanges: handed in a second project without rework.\nHypothesis: shame weakens once the voice is named.\nNext: carry this into conversations with people.\nHomework: one good-enough task a day"),
                    // Daniel: social anxiety
                    List.of("Avoids meetings of more than three people. State: guarded, short answers.\nChanges: stayed for coffee with colleagues for 10 minutes.\nHypothesis: attention turned inward, not outward.\nNext: exposure with the focus on the other person.\nHomework: one question to a colleague every day",
                            "Questions work: the conversation carries itself. State: noticeably freer.\nChanges: went to a birthday party and stayed an hour.\nHypothesis: anxiety drops when attention is on the other person.\nNext: longer gatherings.\nHomework: stay at a gathering half an hour longer than he wants to"),
                    // Helen: after a divorce (finished)
                    List.of("Closing session. State: calm, with a plan.\nChanges: a year ago she did not leave the house, now she works and sees friends.\nHypothesis: adjustment complete, the theme of trust remains.\nNext: end the work, a support plan.\nHomework: reread her own notes from the autumn",
                            "Talked about what helped most. State: grateful, a little sad.\nChanges: named on her own the signs that would tell her of a relapse.\nHypothesis: she has her own tools.\nNext: we are finishing.\nHomework: write herself a letter for a hard day")),
            List.of(
                    new Entry("Rode two stops on my own. Getting on I thought I would not make it, getting off I was surprised it was over.", 4, List.of("metro", "fear")),
                    new Entry("Managed to say no at work today and not beat myself up afterwards. Strange feeling, as if I did something forbidden, but good.", 4, List.of("work", "boundaries")),
                    new Entry("Asked directly instead of hinting. He just said yes. All those years I walked around it.", 4, List.of("relationship")),
                    new Entry("Heavy morning, but I went out. At choir they recognised me and said hello, I thought about it all day.", 3, List.of("mood", "people")),
                    new Entry("Went to the cemetery alone. Told him about work, like I used to. Strange, and lighter.", 2, List.of("dad")),
                    new Entry("Handed in the project on the first try. The voice inside said it was rough, and for the first time I did not listen.", 4, List.of("work", "critic")),
                    new Entry("Asked a colleague about her cat and we talked for fifteen minutes. Not once did I think about how I looked.", 4, List.of("people")),
                    new Entry("Reread my notes from the autumn. That woman could not get out of bed. That was me.", 5, List.of("review"))),
            List.of(
                    thought("The carriage got stuffy", "I am about to faint and nobody will help", "panic", 85,
                            "Once I nearly passed out in a queue", "It has never happened on the metro; my heart races from fear, not illness; I got there and walked home",
                            "This is anxiety, not illness. It fades if I do not run", 40),
                    thought("My manager wrote 'come see me' with no explanation", "I am going to be fired", "anxiety", 75,
                            "Last time a message like this meant an unpleasant talk", "Nobody fired me in five years; the project shipped on time; he writes like that to everyone",
                            "Most likely a work question. I will know in ten minutes", 30),
                    thought("A colleague has not replied for half a day", "She is angry with me, I did something wrong", "anxiety", 80,
                            "She was curt yesterday", "She has a deadline today; she does not reply to others either; last time it was the same and turned out to be nothing",
                            "Most likely she is just busy. If something is wrong, she will say so, as before", 35),
                    thought("Woke at six and could not fall asleep again", "It will always be like this, I will never get used to this city", "hopelessness", 80,
                            "Nothing has changed in three months", "Walks help until noon; people at choir know me now; a month ago I did not go out at all",
                            "Mornings are hard, days are different. It changes slowly, but it changes", 45),
                    thought("Mum called and started crying", "I have to be strong or she will not cope", "guilt", 70,
                            "After the funeral I held it together and it was easier for her", "She said herself she wants to talk about him; when I cried she did not fall apart",
                            "We can grieve together. It does not take her strength away", 40),
                    thought("Spotted a typo in a report I already submitted", "Everyone will see I am not serious", "shame", 85,
                            "A manager once pointed out a mistake in front of everyone", "The report was accepted; nobody noticed; I find typos in other people's texts and think nothing of them",
                            "One letter. The work is done", 30),
                    thought("Invited to a birthday party with ten people", "I will stand alone and everyone will see it", "anxiety", 80,
                            "At the office party I really did stand by the window", "Over coffee with colleagues the conversation flowed; I know how to ask questions; two people I know will be there",
                            "I can come, talk to the people I know and leave when I want", 35),
                    thought("Saw him with his new wife in town", "He moved on and I am stuck", "sadness", 65,
                            "I still think back to that year", "I work, I see friends, I went to the mountains alone; a year ago I did not leave the house",
                            "We both moved on, just along different roads", 30)),
            List.of(
                    "A walk after work, though I did not feel like it. Slower on the way back, and that was nice.",
                    "Bad night. In the morning everything seemed worse than it was. By lunch it had eased.",
                    "Called mum for no reason. Twenty minutes of talking and not a single argument.",
                    "Warm bath · rain on the window · nobody expected anything from me until morning",
                    "Said in the meeting that I cannot make the deadline. Nothing terrible happened. Still surprised.",
                    "The same thought went round all day. On paper it looks smaller.",
                    "Nothing special today. Just an even day, and that is news too.",
                    "Put off calling the doctor again. Tomorrow morning, before I open my email.",
                    "Good breakfast · first yellow leaves on the way to work · a thank-you from a colleague",
                    "Hard after the session, but somehow clean. Like a room tidied after a long time.",
                    "I no longer reach for the phone first thing in the morning. Not sure when that happened.",
                    "Argument with my sister. For the first time without three messages in a row: I managed to wait until evening.",
                    "Dinner with music on. Caught myself humming.",
                    "Hard day. Breathing exercise twice, and the second time it really helped.",
                    "Neighbour's cat on the windowsill · an early bus with no rush · an evening without the news",
                    "Rereading last month's entries. Back then it felt like it would always be this way."),
            "Less anxiety, more control over reactions",
            "Episodes of low mood; reports no suicidal thoughts",
            List.of("ask about her sister's birthday", "check whether the talk with the manager happened",
                    "remind about the two-week break in May"),
            "Reduce anxiety in everyday situations",
            "Restore a regular sleep schedule",
            "Walk at least 20 minutes every day",
            "Call mum once a week without an argument",
            "It got a little easier",
            "Low mood, no plan of self-harm",
            "Managed 4 days out of 7, evenings are the hardest",
            "Hard day at work",
            List.of("work", "tired"),
            List.of("sleep", "walk"),
            List.of("friends"),
            "This one is just for me.",
            "Morning sun · coffee with a friend · finished a book",
            List.of("friends"),
            List.of(
                    List.of("client", "Hello. The breathing exercise did not work yesterday, I lose count on the third round.", "150"),
                    List.of("therapist", "That is normal at the start. Try it shorter: two rounds instead of four, and count out loud.", "146"),
                    List.of("client", "I will try this evening.", "145"),
                    List.of("client", "It worked! Two rounds, and it really is easier.", "120"),
                    List.of("therapist", "Glad to hear it. Bring this to the session and we will look at what exactly helped.", "98"),
                    List.of("therapist", "A reminder about the questionnaire before our meeting, it takes five minutes.", "26")),
            plan("warning_signs", "I do not want to get up in the morning, I cancel plans with friends, thoughts that nothing will change",
                    "coping", "Go outside for 10 minutes; 4-7-8 breathing; a hot shower; the calm playlist",
                    "people", "Kate (friend), we can just sit together; my brother Mark",
                    "places", "The cafe on the corner, the park near home, the library",
                    "professionals", "Therapist, message on Telegram; family doctor",
                    "environment", "Keep medication at my brother's; no drinking alone",
                    "reasons", "My dog Biscuit, a trip to Lviv in the autumn, mum"),
            List.of("Ask Olivia about sleep and boundaries with her mother", "Idea: a group meeting for anxious clients",
                    "Reread on behavioural activation"),
            "Kharkiv oblast",
            "National Psychological Association",
            "Updated supervision guidance for practising psychologists",
            "en");
}

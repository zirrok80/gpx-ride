package de.gpxride;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class Workout {
    static double lapPosition(double meters, double lapLength) {
        double position = meters % lapLength;
        return position < 0 ? position + lapLength : position;
    }

    record Block(String name, long millis, int percentFtp) {
        int watts(int ftp) {
            return Math.max(1, (int) Math.round(ftp * (percentFtp / 100.0)));
        }
    }

    record Plan(String id, String name, Category category, List<Block> blocks, String description) {
        Plan {
            blocks = List.copyOf(blocks);
        }

        // Plans without a written description keep the four-argument form.
        Plan(String id, String name, Category category, List<Block> blocks) {
            this(id, name, category, blocks, null);
        }

        long duration() {
            return blocks.stream().mapToLong(Block::millis).sum();
        }
    }

    enum Category {
        RECOVERY("Erholung", "Locker einrollen und aktiv regenerieren"),
        ENDURANCE("Ausdauer", "Gleichmäßige Grundlagenfahrten und aerobe Aufbauten"),
        TEMPO("Tempo & Sweet Spot", "Längere Belastungen unterhalb der Schwelle"),
        THRESHOLD("Schwelle", "Intervalle rund um deine FTP"),
        VO2_MAX("VO₂max", "Harte Intervalle für die maximale Sauerstoffaufnahme"),
        SPRINT("Sprint & Anaerob", "Kurze, explosive Belastungen");

        final String title;
        final String description;

        Category(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    static List<Plan> plansIn(Category category) {
        return PLANS.stream().filter(plan -> plan.category() == category)
            .sorted(Comparator.comparingLong(Plan::duration)).toList();
    }
    static List<Plan> shortPlans() {
        return PLANS.stream().filter(plan -> plan.duration() <= 30 * 60_000L)
            .sorted(Comparator.comparingLong(Plan::duration)).toList();
    }

    static final List<Plan> PLANS = List.of(
        new Plan("workout:recovery-30", "Recovery", Category.RECOVERY, List.of(
            block("Einrollen", 5, 45), block("Locker fahren", 20, 50), block("Ausrollen", 5, 45)),
            "Kurze aktive Erholung zum Einrollen und Regenerieren – der ideale Tag nach einer harten Einheit."),
        new Plan("workout:endurance-45", "Grundlage", Category.ENDURANCE, List.of(
            block("Einrollen", 5, 50), block("Grundlage", 35, 65), block("Ausrollen", 5, 45)),
            "Eine lange, ruhige Fahrt im aeroben Bereich. Grundlagen-Aufbau ohne intensive Belastung."),
        new Plan("workout:tempo-82", "Tempo", Category.TEMPO, tempoBlocks(),
            "Tempo training: the goal of this training is to spend time in Zone 3 at an intensity where the use of sugar and fats as fuel is equal. Time spent in this zone increases muscle glycogen storages."),
        new Plan("workout:long-ride-85", "Die lange Fahrt", Category.ENDURANCE, longRideBlocks(),
            "Long base ride to give the endurance needed to tackle the Zwift Fondo. We will increase the overall duration of this workout each week while maintaining a similar structure for the workouts. The focus here is on foundational fitness which will support the shorter and harder mid-week intervals."),
        new Plan("workout:aerobic-builds-90", "Aerobe Aufbauten", Category.ENDURANCE, aerobicBuildsBlocks(),
            "It's all about that Base. Right? Today we're getting into some aerobic fitness with a little bit of direction. Nothing hard today, but lots of time doing some \"work\". Don't adjust the watts up at all today as some lower effort will be good for us. On the other hand if you are tired and need to click the down button on the \"higher\" watts, today is the day to do so. A bit longer so don't forget a snack and a couple of bottles with mix. Get used to forcing the hydration as it's going to be important for race day."),
        new Plan("workout:sweet-spot-55", "Sweet Spot", Category.TEMPO, sweetSpotBlocks(),
            "Cycling is about becoming comfortable at being uncomfortable. This type of effort is exactly that! The initial power will not hurt the legs but as the effort goes on and you start using up the substrate (fuel) in your body, it's amazing how quickly a relatively easy effort can turn quite nasty on you. A 20min effort is the main set, then once the legs are carrying some fatigue, we'll move onto 5 x 1min bang on FTP."),
        new Plan("workout:over-unders-33", "Over-Unders", Category.THRESHOLD, overUndersBlocks(),
            "This workout is based on the well documented 'over - under' style workout, where you repeatedly tip yourself above and dip below your threshold power. You should get plenty of rest during the 1 minute at 90% of FTP to enable you to manage the 2 minutes spent slightly above your threshold."),
        new Plan("workout:vo2max-37", "VO₂max", Category.VO2_MAX, intervals(),
            "Vier harte Drei-Minuten-Intervalle oberhalb der Schwelle mit kurzen Erholungen – Training für die maximale Sauerstoffaufnahme."),
        new Plan("workout:famous-4020s-60", "Die berühmten 40/20er", Category.VO2_MAX, famousBlocks(),
            "According to the cannondale coach this is a classic and famous interval training."),
        new Plan("workout:gorby-60", "The Gorby", Category.VO2_MAX, gorbyBlocks(),
            "AKA 'The Quitter'. This is a tough workout that you may be unable to finish. Give it your all and remember that riding to failure pays in both mental and physical gains. You should use this workout to hone your climbing potential after you've developed a solid FTP. Perform 1-2x per week for best results."),
        new Plan("workout:sst-med-85", "SST (Med)", Category.TEMPO, sstMedBlocks(),
            "Sweet Spot Training (or SST for short) will give great bang for buck as you can spend quite a bit of time in the Sweet Spot of your power curve without building up undue amounts of training stress. You can do this workout as much as you'd like and watch your FTP rise over time."),
        new Plan("workout:norwegian-method-120", "Die norwegische Methode", Category.ENDURANCE, norwegianBlocks(),
            "The Norwegian Method of endurance training is pushing at the upper end of your aerobic zone in short intervals. By short, we mean intervals less than 20 minutes long, which is fairly short in endurance training. This workout is equally about mental and physical toughness. The physical toll on your body will not be extreme, but the sheer number of intervals will test your repeatability and mental resilience. Enjoy those two-minute recoveries between each endurance interval!"),
        new Plan("workout:race-ready-31", "Rennbereit", Category.THRESHOLD, raceReadyBlocks(),
            "This session is about race replication. Short intense efforts, followed by longer sustained efforts. Led by Time Trial Specialist, Kristin Armstrong. These workouts have been designed and tested by some of the best cyclists in the world. Olympians and World Champions such as Sir Bradley Wiggins, Fabian Cancellara, Dame Sarah Storey and Kristin Armstrong."),
        new Plan("workout:on-the-count-of-three-30", "Auf drei gezählt", Category.VO2_MAX, countOfThreeBlocks(),
            "On the Count of Three is a VO2 max workout that combines three-minute intervals with a short 20-second rest between each minute. This workout is not for the faint of heart. Do not be deceived by the short time span of this workout. It accomplishes exactly what it needs to accomplish."),
        // New plans from the classic Zwift workout library (whatsonzwift.com).
        new Plan("workout:easy-hour", "Die leichte Stunde", Category.RECOVERY, List.of(
            block("Leichte Fahrt", 60, 55)),
            "Today is an Active Recovery day targeting ONLY Active Recovery. Focus on relaxing on the bike and enjoying the ride."),
        new Plan("workout:active-recovery", "Aktive Erholung", Category.RECOVERY, activeRecoveryBlocks(),
            "You get faster when you are resting and recovering, not when you are working hard!! Rest days are about going easy enough to really allow your legs to recover."),
        new Plan("workout:quick-active-recovery", "Schnelle aktive Erholung", Category.RECOVERY, List.of(
            ramp("Aufwärmen", 5, 30, 50), block("Locker fahren", 10, 50), ramp("Ausrollen", 5, 50, 30)),
            "If you're short on time but still want to go for a spin, this is the workout for you. Today's ride is a short active recovery session, perfect for absorbing training gains while also keeping the body moving."),
        new Plan("workout:recovery-ride-with-activations", "Erholungsfahrt mit Aktivierungen", Category.RECOVERY,
            recoveryActivationsBlocks(),
            "This is the perfect workout if you're looking to add a bit of activation to your recovery ride. It doesn't take much to turn your leg muscles on, so we're only including a few one-minute intervals throughout today's session. The rest of the ride is done at a low intensity, so this is an ideal session for a recovery day or the day before a hard workout."),
        new Plan("workout:smooth-as-silk", "Smooth as Silk", Category.RECOVERY, List.of(
            ramp("Aufwärmen", 10, 35, 50), block("Locker fahren", 20, 50), ramp("Ausrollen", 10, 50, 35)),
            "If you're short on time but still want to do a recovery ride, this is the workout for you. This is a short active recovery session that helps increase blood flow and absorb training gains. Without recovery sessions like this, you would never get stronger. So let's sit on the saddle, relax, and spin the legs away."),
        // Endurance plans from the classic Zwift workout library.
        new Plan("workout:across-the-endurance-landscape", "Quer durch die Ausdauer-Landschaft", Category.ENDURANCE,
            acrossEnduranceBlocks(),
            "Have you ever found yourself bored during an endurance ride? Today's workout is designed to eliminate that mindset as we will be traveling across the endurance landscape from beginning to end. We have the entire spectrum of endurance in front of us, complete with short and sharp intervals, plus long and steady builds that feed the soul. Let's enjoy this one while also building our aerobic engine."),
        new Plan("workout:aerobic-overload", "Aerobe Überlastung", Category.ENDURANCE, aerobicOverloadBlocks(),
            "This workout teaches your body to produce power under fatigue, with the first 90 minutes being an appetizer to the entrée: 2x10-minute Tempo intervals. Normally, 10 minutes of Tempo wouldn't be too hard, but let's see how your legs feel after 90 minutes of high-quality endurance riding. This is a great session for practicing your fueling strategy because your carbohydrate stores will need to be topped off for the final portion of the workout."),
        new Plan("workout:max-fatburn", "Maximaler Fettverbrauch", Category.ENDURANCE, maxFatburnBlocks(),
            "Max Fatburn is simple, yet effective. Intervals that straddle the edge of your aerobic zone accelerate adaptations that lead to incredible fitness gains. This 75-minute workout is a no-frills way to add bricks to your durability foundation."),
        new Plan("workout:back-to-basics", "Zurück zu den Grundlagen", Category.ENDURANCE, backToBasicsBlocks(),
            "This is the very first session of the Dirt Destroyer, which takes us back to basics and focuses on developing your endurance and aerobic conditioning which are fundamental attributes for anyone looking to train hard, hold their form and perform in a mountain bike event. We are going to push ourselves right up to our threshold, by completing 6 efforts, split in to two blocks of 3 efforts (85%, 95% and 100% of our FTP). The first effort within each block alternates between your chosen cadence and a low cadence of 65rpm. As the intensity of each effort goes up, the volume goes down!"),
        new Plan("workout:endurance-1", "Ausdauer #1", Category.ENDURANCE, enduranceOneBlocks(),
            "After warming up, the focus is on improving your aerobic endurance. The main set consists of a steady aerobic effort with target power at 70%. However, every 5 minutes you will perform a 10 second surge at 130%."),
        new Plan("workout:steady-zone-2-block", "Zone 2 am Stück", Category.ENDURANCE, List.of(
            ramp("Aufwärmen", 10, 40, 65), block("Zone 2", 40, 65), ramp("Ausrollen", 10, 65, 40)),
            "Sometimes the simplest answer is the right one. When it comes to improving your cycling fitness and performance, most of us know about the magical Zone 2. But sometimes, we overcomplicate things, and the end result is confusion and fatigue. Sometimes, the best way to do a Zone 2 ride is to dive right into it. That's what this session is. Nothing fancy, we're getting straight to the point with 40 minutes of Zone 2."),
        // Sweet-spot plans from the classic Zwift workout library.
        new Plan("workout:sst-short", "SST kurz", Category.TEMPO, sstShortBlocks(),
            "Sweet Spot Training (or SST for short) will give great bang for buck. Training at around 90 percent of your threshhold (aka the Sweet Spot) is useful because you can spend quite a bit of time there without building up undue amounts of training stress. You can do this workout as much as you'd like and watch your FTP rise over time."),
        new Plan("workout:big-gear-sst-3x5", "Big Gear SST", Category.TEMPO, bigGearSstBlocks(),
            "Time to pound more pebbles! We're going aim for 15min of SST today!"),
        new Plan("workout:sweet-spot-pyramid-50min", "Sweet-Spot-Pyramide", Category.TEMPO, sweetSpotPyramidBlocks(),
            "A sweet spot focused workout where you'll accumulate 50min in total at that intensity."),
        new Plan("workout:sweet-spot-builds", "Sweet-Spot-Aufbauten", Category.TEMPO, sweetSpotBuildsBlocks(),
            "We're in a recovery week here, but still have some \"work\" to do. The sweet spot is a great zone to work during a recovery week as we won't be heading above the threshold zone at all, so no stress, right? Seriously though, these should be somewhat comfortable builds and if at any point they feel overtly \"hard\" you should come down on the watts just a bit to allow recovery. As with any workout we want to focus on smooth riding, efficient pedal strokes, and a quiet upper body as we work. The Sweet Spot zone is one we need to be comfortable in for gravel, so get ya some!"),
        // Threshold plans from the classic Zwift workout library.
        new Plan("workout:864min-threshold", "8/6/4-Minuten-Schwelle", Category.THRESHOLD, threshold864Blocks(),
            "In gravel racing I find there is often much more time above the 80-85% of FTP zone than road racing, and with that also a lot of time at or above threshold. Steeper climbs, softer road surface, and more time spent riding alone are all reasons your watts may sneak up into this zone. This workout will give us some good solid work in that zone and help us find some comfort inside the pain that is found at your \"FTP\". A total of near 30 minutes there today, so take care of yourself with lots of good hydration and snacks if necessary."),
        new Plan("workout:cruise-intervals-1", "Kreuzfahrts-Intervalle", Category.THRESHOLD, cruiseIntervalsBlocks(),
            "Today's session consists of sustained cruise intervals. However, each cruise interval is proceeded by a hard Zone 5 interval. Cruise intervals are performed within Zone 4, however we are changing the target power every minute from slightly up and down within a narrow power band. Focus on controlled breathing and pedaling at a cadence similar to your time trial cadence."),
        new Plan("workout:ftp-boosters", "FTP-Booster", Category.THRESHOLD, ftpBoostersBlocks(),
            "This session is all about increasing your FTP by maintaining a sub FTP baseline intensity with brief surges up and over at Vo2 capacity. A popular and testing workout. These workouts have been designed and tested by some of the best cyclists in the world. Olympians and World Champions such as Sir Bradley Wiggins, Fabian Cancellara, Dame Sarah Storey and Kristin Armstrong."),
        new Plan("workout:kirizuma", "Kirizuma", Category.THRESHOLD, kirizumaBlocks(),
            "The main set today features intervals shaped like the famous Japanese roofs for which this workout is named."),
        new Plan("workout:hard-starts-1", "Harte Starts", Category.THRESHOLD, hardStartsBlocks(),
            "Another threshold focused session that adds an element of MTB specificity. The main set of intervals consist of 7min descending threshold efforts that are preceded by a high intensity 30sec effort. This session closely reflects the demands you will face in a cross country race, with a hard start or surge at the beginning of a long, sustained effort."),
        // VO2 max plans from the classic Zwift workout library.
        new Plan("workout:6x2-vo2-max", "6×2 VO₂max", Category.VO2_MAX, sixByTwoVo2Blocks(),
            "Here we are again with some 2 minutes at upper VO2 zone. This is the hardest sustained efforts we'll complete for this plan, but I think you are ready. It's really important to mentally find a place to go where you can get through these efforts with a good attitude. No way around it, these hurt. Using those fast RPM's will absolutely help here as you just have to keep the trainer from bogging you down here. A warm up, and then 6x's 2 minutes at 120% with 2 minutes break between. Be ready, these efforts will feel like they are coming FAST!"),
        new Plan("workout:lox", "LOX", Category.VO2_MAX, loxBlocks(),
            "LOX is shorthand for liquid oxygen, which is used in rocket boosters. That is how your legs will feel after that workout - ROCKETS!"),
        new Plan("workout:vo2-max-4x4-4020", "VO₂max 4×40/20", Category.VO2_MAX, vo2Max4020Blocks(),
            "This workout features some more VO2 Max work. Today, we'll be aiming for just a little more VO2 Max time, but also incorporating a 40/20 interval approach which will challenge you for sure! Let's make it happen today! REMINDER: You can always adjust the FTP bias via the arrow keys on your keyboard, or the Zwift Companion app. Once you get over threshold, using a %FTP for workout prescription can get murky, so always adjust as needed."),
        new Plan("workout:the-ganna", "The Ganna", Category.VO2_MAX, gannaBlocks(),
            "Filipo Ganna, equally comfortable on the track for a 4min race as he is during a three-week Grand Tour, is known for his ability to generate huge power in the 3–5min range. This range is a great proxy for an athlete's VO2 Max, which is the maximum amount of oxygen your body is able to use during exercise. Today's workout will put you through the paces of a VO2 Max workout, Ganna-style!"),
        new Plan("workout:4020s-1", "40/20er #1", Category.VO2_MAX, fortyTwentiesBlocks(),
            "The 40/20 sessions consist of 40sec above your threshold pace, followed by 20sec of rest. By continually lifting power above what is comfortable, you will improve your ability to recover from hard efforts. Monitor your heart rate before and after each interval. Has heart rate increased significantly over the course of the efforts?"),

        // Additional workouts from https://whatsonzwift.com/workouts (listed by original title in README).
        new Plan("workout:high-cadence-recovery", "Erholung mit hoher Trittfrequenz", Category.RECOVERY,
            highCadenceRecoveryBlocks()),
        new Plan("workout:endurance-double-shift", "Ausdauer 2 × 30 min", Category.ENDURANCE, List.of(
            ramp("Aufwärmen", 10, 45, 70), block("Grundlage", 30, 68), block("Erholung", 8, 50),
            block("Grundlage", 30, 68), block("Grundlage", 3, 60), ramp("Ausrollen", 9, 65, 45))),
        new Plan("workout:varied-tempo-2", "Variables Tempo 2 × 15 min", Category.TEMPO, variedTempoBlocks()),
        new Plan("workout:sweet-spot-anchor", "Sweet Spot 4 × 10 min", Category.TEMPO, sweetSpotAnchorBlocks()),
        new Plan("workout:2x20-ftp-intervals", "Schwelle 2 × 20 min", Category.THRESHOLD, List.of(
            ramp("Aufwärmen", 10, 40, 85), block("Einrollen", 5, 65), block("Schwelle", 20, 100),
            block("Erholung", 10, 50), block("Schwelle", 20, 100), ramp("Ausrollen", 15, 75, 55))),
        new Plan("workout:vo2-max-3x3", "VO₂max 3 × 3 min", Category.VO2_MAX, vo2MaxThreeByThreeBlocks()),
        new Plan("workout:fun-sprints-and-fast-legs", "Fun Sprints and Fast Legs", Category.SPRINT, funSprintsBlocks()),
        new Plan("workout:sprint", "Sprint!", Category.SPRINT, sprintBlocks()),
        new Plan("workout:renewal", "Regeneration mit Trittwechseln", Category.RECOVERY, renewalBlocks()),
        new Plan("workout:30-second-leg-activators", "Erholung mit 30-Sekunden-Aktivierungen", Category.RECOVERY,
            legActivatorBlocks()),
        new Plan("workout:aerobic-triple-rhythm", "Ausdauer 3 × 5 min", Category.ENDURANCE, List.of(
            ramp("Aufwärmen", 7, 45, 70), block("Grundlage", 5, 72), secs("Erholung", 90, 50),
            block("Grundlage", 5, 72), secs("Erholung", 90, 50), block("Grundlage", 5, 72),
            ramp("Ausrollen", 5, 65, 45))),
        new Plan("workout:endurance-marathon-builder", "Ausdauer 6 × 10 min", Category.ENDURANCE,
            enduranceMarathonBlocks()),
        new Plan("workout:resilience-ride", "Sweet Spot 3 × 5 min", Category.TEMPO, List.of(
            ramp("Aufwärmen (80 U/min)", 5, 50, 70), block("Sweet Spot (85 U/min)", 5, 90),
            block("Erholung (80 U/min)", 1, 50), block("Sweet Spot (85 U/min)", 5, 90),
            block("Erholung (80 U/min)", 1, 50), block("Sweet Spot (85 U/min)", 5, 90),
            ramp("Ausrollen", 5, 70, 50))),
        new Plan("workout:double-sweet-anchor", "Sweet Spot 2 × 20 min", Category.TEMPO, List.of(
            ramp("Aufwärmen", 10, 45, 70), block("Tempo", 2, 82), block("Einrollen", 3, 60),
            block("Sweet Spot", 20, 90), block("Erholung", 5, 60), block("Sweet Spot", 20, 90),
            ramp("Ausrollen", 10, 65, 45))),
        new Plan("workout:over-unders-4x4", "Over-Unders 4 × 4 min", Category.THRESHOLD, overUndersFourBlocks()),
        new Plan("workout:threshold-power-forge", "Schwelle 4 × 10 min", Category.THRESHOLD, thresholdForgeBlocks()),
        new Plan("workout:vo2-blast", "VO₂ Blast", Category.VO2_MAX, vo2BlastBlocks()),
        new Plan("workout:vo2-max-3min-2min", "VO₂max 3- und 2-Minuten-Intervalle", Category.VO2_MAX,
            vo2ThreeAndTwoBlocks()),
        new Plan("workout:anaerobic-blasts", "Anaerobe 30-Sekunden-Intervalle", Category.SPRINT, anaerobicBlastsBlocks()),
        new Plan("workout:microbursts-10-20-30", "Microbursts 10/20/30", Category.SPRINT, microburstBlocks()),
        // https://whatsonzwift.com/workouts/30-minutes-to-burn
        new Plan("workout:control-the-burn", "Control the Burn", Category.THRESHOLD, controlTheBurnBlocks()),
        new Plan("workout:make-it-sting", "Make It Sting", Category.SPRINT, makeItStingBlocks()),
        new Plan("workout:brisk-burn", "Brisk Burn", Category.TEMPO, briskBurnBlocks()),
        new Plan("workout:atovers", "At/Overs", Category.THRESHOLD, atOversBlocks()),
        new Plan("workout:speed-surge", "Speed Surge", Category.VO2_MAX, speedSurgeBlocks()),
        new Plan("workout:terrain-toner", "Terrain Toner", Category.ENDURANCE, terrainTonerBlocks()),
        new Plan("workout:emilys-short-mix", "Emily’s Short Mix", Category.VO2_MAX, emilysShortMixBlocks()));

    private static Block block(String name, int minutes, int percentFtp) {
        return new Block(name, minutes * 60_000L, percentFtp);
    }

    private static Block secs(String name, int seconds, int percentFtp) {
        return new Block(name, seconds * 1000L, percentFtp);
    }

    // A ramp becomes one steady block at its midpoint percentage.
    private static Block ramp(String name, int minutes, int from, int to) {
        return ramp(name, minutes * 60_000L, from, to);
    }

    private static Block ramp(String name, long millis, int from, int to) {
        return new Block(name, millis, (from + to) / 2);
    }

    private static List<Block> repeat(int times, Block... cycle) {
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            for (Block part : cycle) blocks.add(part);
        }
        return blocks;
    }

    // Zwift "Tempo": warm-up, four tempo blocks, a varied-cadence middle set,
    // then four one-minute FTP bursts. 82 minutes.
    private static List<Block> tempoBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 73));
        blocks.addAll(repeat(4, block("Tempo", 4, 88), block("Erholung", 2, 53)));
        blocks.add(block("Erholung", 2, 53));
        blocks.add(block("Tempo", 3, 86));
        blocks.add(block("Tempo", 3, 89));
        blocks.add(block("Erholung", 3, 53));
        blocks.add(block("Tempo", 3, 89));
        blocks.add(block("Tempo", 3, 86));
        blocks.add(block("Erholung", 3, 53));
        blocks.add(block("Tempo", 3, 86));
        blocks.add(block("Tempo", 3, 89));
        blocks.add(block("Erholung", 3, 53));
        blocks.addAll(repeat(4, block("FTP", 1, 100), block("Erholung", 3, 53)));
        blocks.add(ramp("Ausrollen", 3, 53, 40));
        return blocks;
    }

    // Zwift "The Long Ride": a base ride with surges that climb in intensity.
    private static List<Block> longRideBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 50, 75));
        blocks.add(block("Grundlage", 5, 75));
        blocks.addAll(repeat(7, block("Ausdauer-Intervall", 2, 95), block("Erholung", 1, 55)));
        blocks.add(block("Grundlage", 6, 75));
        blocks.add(block("Intervall", 4, 90));
        blocks.add(block("Grundlage", 6, 75));
        blocks.add(block("Intervall", 4, 95));
        blocks.add(block("Grundlage", 6, 75));
        blocks.add(block("Intervall", 4, 100));
        blocks.add(block("Grundlage", 6, 75));
        blocks.add(block("Intervall", 4, 105));
        blocks.add(ramp("Ausrollen", 9, 75, 50));
        return blocks;
    }

    // Zwift "Aerobic Builds": short tempo steps, longer builds, then sweet spot.
    private static List<Block> aerobicBuildsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 45, 65));
        blocks.addAll(repeat(3, block("Tempo", 1, 70), block("Tempo", 1, 80),
            block("Tempo", 1, 85), block("Erholung", 1, 60)));
        blocks.addAll(repeat(3, block("Grundlage", 3, 60), block("Tempo", 3, 70),
            block("Tempo", 3, 80), block("Sweet Spot", 3, 90)));
        blocks.addAll(repeat(4, block("Sweet Spot", 4, 80), block("Erholung", 2, 70)));
        blocks.add(ramp("Ausrollen", 8, 55, 45));
        return blocks;
    }

    // Zwift "Sweet Spot": a 20-minute sweet-spot effort capped by five one-minute
    // FTP bursts. 55 minutes.
    private static List<Block> sweetSpotBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 3, 45, 60));
        blocks.add(block("Einrollen", 1, 60));
        blocks.add(block("Einrollen", 1, 65));
        blocks.add(block("Einrollen", 1, 81));
        blocks.add(block("Einrollen", 1, 109));
        blocks.add(block("Erholung", 2, 50));
        blocks.add(block("Sweet Spot", 4, 95));
        blocks.add(block("Erholung", 3, 50));
        blocks.add(ramp("Sweet Spot", 20, 85, 91));
        blocks.add(block("Erholung", 2, 50));
        blocks.addAll(repeat(5, block("FTP", 1, 100), block("Erholung", 2, 50)));
        blocks.add(ramp("Ausrollen", 2, 50, 40));
        return blocks;
    }

    // Zwift "Over-Unders": tip above and dip below threshold repeatedly.
    private static List<Block> overUndersBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 40, 105));
        blocks.add(block("Regeneration", 2, 50));
        blocks.addAll(repeat(3, block("Über-Intervall", 2, 105), block("Unter-Intervall", 1, 90)));
        blocks.add(block("Pause", 3, 51));
        blocks.addAll(repeat(3, block("Über-Intervall", 2, 105), block("Unter-Intervall", 1, 91)));
        blocks.add(ramp("Ausrollen", 5, 70, 40));
        return blocks;
    }

    private static List<Block> intervals() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(block("Einrollen", 8, 55));
        for (int i = 1; i <= 4; i++) {
            blocks.add(block("Intervall " + i + " von 4", 3, 115));
            blocks.add(block("Erholung", 3, 55));
        }
        blocks.add(block("Ausrollen", 5, 45));
        return blocks;
    }

    // The classic 40/20 sprint set: three blocks of 40s/20s intervals. 60 minutes.
    private static List<Block> famousBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 25, 73));
        blocks.addAll(repeat(12, secs("Sprint", 40, 120), secs("Erholung", 20, 55)));
        blocks.add(block("Erholung", 5, 66));
        blocks.addAll(repeat(12, secs("Sprint", 40, 120), secs("Erholung", 20, 55)));
        blocks.add(block("Erholung", 5, 66));
        blocks.addAll(repeat(6, secs("Sprint", 40, 120), secs("Erholung", 20, 55)));
        blocks.add(ramp("Ausrollen", 10, 55, 25));
        return blocks;
    }

    // Zwift "The Gorby": five hard five-minute reps. A full hour.
    private static List<Block> gorbyBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 30, 80));
        blocks.addAll(repeat(5, block("Intervall", 5, 110), block("Erholung", 5, 55)));
        return blocks;
    }

    // Zwift "SST (Med)": two sweet-spot sets bracketing a short FTP burst. 85 minutes.
    private static List<Block> sstMedBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 85));
        blocks.addAll(repeat(3, block("Sweet Spot", 5, 95), block("Erholung", 5, 86)));
        blocks.add(block("Erholung", 3, 50));
        blocks.add(block("Spurt", 1, 110));
        blocks.add(block("Erholung", 1, 50));
        blocks.addAll(repeat(3, block("Sweet Spot", 5, 95), block("Erholung", 5, 86)));
        blocks.add(ramp("Ausrollen", 10, 75, 55));
        return blocks;
    }

    // Norwegian endurance method: eight long aerobic reps with short recoveries. 2 hours.
    private static List<Block> norwegianBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 70));
        blocks.add(block("Überleitung", 6, 55));
        blocks.addAll(repeat(8, block("Grundlage", 10, 75), block("Erholung", 2, 50)));
        blocks.add(ramp("Ausrollen", 8, 55, 40));
        return blocks;
    }

    // Zwift "Race Ready": short sprints around sustained threshold work. 31 minutes.
    private static List<Block> raceReadyBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 3, 35, 55));
        blocks.add(secs("Sprint", 30, 150));
        blocks.add(secs("Erholung", 30, 55));
        blocks.add(block("Schwelle", 4, 95));
        blocks.add(secs("Erholung", 90, 55));
        blocks.add(block("Spurt", 1, 115));
        blocks.add(secs("Erholung", 30, 55));
        blocks.add(block("Schwelle", 4, 95));
        blocks.add(secs("Erholung", 90, 55));
        blocks.add(secs("Sprint", 30, 150));
        blocks.add(secs("Erholung", 30, 55));
        blocks.add(block("Schwelle", 4, 95));
        blocks.add(secs("Erholung", 90, 55));
        blocks.add(block("Spurt", 1, 115));
        blocks.add(secs("Erholung", 30, 55));
        blocks.add(block("Schwelle", 4, 95));
        blocks.add(ramp("Ausrollen", 3, 55, 35));
        return blocks;
    }

    // Three hard minutes separated by 20-second rests.
    private static List<Block> vo2Burst() {
        List<Block> burst = new ArrayList<>();
        burst.add(block("Intervall", 1, 109));
        burst.add(secs("Erholung", 20, 45));
        burst.add(block("Intervall", 1, 109));
        burst.add(secs("Erholung", 20, 45));
        burst.add(block("Intervall", 1, 109));
        return burst;
    }

    // Zwift "On the Count of Three": ramped VO2 bursts with 20-second rests and
    // three free-ride recoveries, then a final burst into the cool-down. 30 minutes.
    private static List<Block> countOfThreeBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 3, 45, 65));
        blocks.add(ramp("Anlauf", 30_000L, 105, 110));
        blocks.add(ramp("Anlauf", 30_000L, 45, 65));
        blocks.add(ramp("Anlauf", 30_000L, 105, 110));
        blocks.add(ramp("Anlauf", 90_000L, 45, 65));
        for (int set = 0; set < 3; set++) {
            blocks.addAll(vo2Burst());
            blocks.add(block("Freifahrt", 2, 50));
        }
        blocks.addAll(vo2Burst());
        blocks.add(ramp("Ausrollen", 4, 65, 35));
        return blocks;
    }

    // "Across the Endurance Landscape": the whole aerobic spectrum, from short
    // surges to long steady builds. 54 minutes.
    private static List<Block> acrossEnduranceBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 65));
        blocks.addAll(repeat(2, secs("Anspurung", 20, 78), secs("Ausdauer", 220, 66)));
        blocks.add(block("Erholung", 2, 55));
        blocks.add(block("Ausdauer", 2, 60));
        blocks.add(block("Ausdauer", 2, 65));
        blocks.add(block("Ausdauer", 4, 68));
        blocks.add(block("Ausdauer", 5, 73));
        blocks.add(block("Erholung", 2, 60));
        blocks.add(block("Ausdauer", 4, 67));
        blocks.add(block("Ausdauer", 5, 75));
        blocks.add(block("Erholung", 1, 55));
        blocks.addAll(repeat(2, secs("Anspurung", 30, 78), secs("Ausdauer", 150, 66)));
        blocks.add(block("Ausrollen", 3, 50));
        return blocks;
    }

    // "Aerobic Overload": a long aerobic build, then two ten-minute tempo
    // efforts to finish. 2 hours 5 minutes.
    private static List<Block> aerobicOverloadBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 70));
        blocks.add(block("Einrollen", 4, 55));
        blocks.add(block("Ausdauer", 3, 60));
        blocks.add(block("Ausdauer", 3, 70));
        blocks.add(block("Ausdauer", 3, 80));
        blocks.addAll(repeat(3, block("Ausdauer", 6, 70), block("Erholung", 3, 55)));
        blocks.add(block("Ausdauer", 3, 80));
        blocks.add(block("Ausdauer", 3, 70));
        blocks.add(block("Ausdauer", 3, 60));
        blocks.addAll(repeat(3, block("Ausdauer", 8, 65), block("Erholung", 2, 50)));
        blocks.addAll(repeat(2, block("Tempo", 10, 85), block("Erholung", 3, 50)));
        blocks.add(ramp("Ausrollen", 10, 55, 35));
        return blocks;
    }

    // "Max Fatburn": four ten-minute fatburn efforts with free rides between,
    // framed by short ramps. 75 minutes.
    private static List<Block> maxFatburnBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 45, 65));
        blocks.add(ramp("Anspurung", 1, 95, 101));
        blocks.add(ramp("Überleitung", 1, 45, 65));
        blocks.add(ramp("Überleitung", 1, 75, 80));
        blocks.add(ramp("Überleitung", 2, 45, 65));
        blocks.addAll(repeat(4, block("Fettverbrennung", 10, 80), block("Freifahrt", 2, 50)));
        blocks.add(block("Fettverbrennung", 10, 80));
        blocks.add(ramp("Ausrollen", 7, 65, 45));
        return blocks;
    }

    // "Back to Basics": warm-up, two sets of surges and steady efforts up to
    // threshold, then a long cool-down. 69 minutes.
    private static List<Block> backToBasicsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 7, 44, 75));
        blocks.add(secs("Anspurung", 30, 109));
        blocks.add(block("Erholung", 3, 50));
        blocks.add(secs("Anspurung", 30, 109));
        blocks.add(block("Erholung", 5, 50));
        blocks.addAll(repeat(8, block("Ausdauer", 1, 85)));
        blocks.add(secs("Überleitung", 90, 50));
        blocks.add(block("Sweet Spot", 5, 95));
        blocks.add(secs("Überleitung", 90, 50));
        blocks.add(block("Schwelle", 3, 100));
        blocks.add(block("Erholung", 5, 50));
        blocks.addAll(repeat(8, block("Ausdauer", 1, 85)));
        blocks.add(secs("Überleitung", 90, 50));
        blocks.add(block("Sweet Spot", 5, 95));
        blocks.add(secs("Überleitung", 90, 50));
        blocks.add(block("Schwelle", 3, 100));
        blocks.add(block("Ausrollen", 10, 50));
        return blocks;
    }

    // "Endurance #1": a steady aerobic set with a ten-second surge every five
    // minutes. One hour.
    private static List<Block> enduranceOneBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 6, 45, 75));
        blocks.add(block("Einrollen", 1, 50));
        blocks.add(block("Anspurung", 1, 109));
        blocks.add(block("Erholung", 2, 50));
        blocks.add(ramp("Überleitung", 3, 50, 90));
        blocks.add(block("Ausdauer", 4, 90));
        blocks.add(block("Erholung", 3, 50));
        blocks.addAll(repeat(7, secs("Anspurung", 10, 130), secs("Ausdauer", 290, 70)));
        blocks.add(ramp("Ausrollen", 5, 75, 45));
        return blocks;
    }

    // "SST Short": four sweet-spot reps in fifty minutes.
    private static List<Block> sstShortBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 40, 85));
        blocks.addAll(repeat(4, block("Sweet Spot", 5, 96), block("Erholung", 5, 89)));
        blocks.add(ramp("Ausrollen", 5, 75, 55));
        return blocks;
    }

    // "Big Gear SST": sprints and three ramped sweet-spot efforts. 35 minutes.
    private static List<Block> bigGearSstBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 40, 75));
        blocks.addAll(repeat(3, secs("Anspurung", 30, 105), secs("Erholung", 30, 65)));
        blocks.add(block("Erholung", 2, 50));
        blocks.add(ramp("Sweet Spot", 5, 88, 95));
        blocks.add(secs("Erholung", 150, 65));
        blocks.add(ramp("Sweet Spot", 5, 88, 95));
        blocks.add(secs("Erholung", 150, 65));
        blocks.add(ramp("Sweet Spot", 5, 88, 95));
        blocks.add(ramp("Ausrollen", 5, 65, 40));
        return blocks;
    }

    // "Sweet Spot Pyramid": ten-minute sweet-spot efforts that climb and fall,
    // with short recoveries. 72 minutes.
    private static List<Block> sweetSpotPyramidBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 50, 80));
        blocks.add(block("Erholung", 2, 55));
        blocks.add(block("Sweet Spot", 10, 88));
        blocks.add(block("Erholung", 2, 55));
        blocks.add(block("Sweet Spot", 10, 90));
        blocks.add(block("Erholung", 2, 55));
        blocks.add(block("Sweet Spot", 10, 93));
        blocks.add(block("Erholung", 2, 55));
        blocks.add(block("Sweet Spot", 10, 90));
        blocks.add(block("Erholung", 2, 55));
        blocks.add(block("Sweet Spot", 10, 88));
        blocks.add(ramp("Ausrollen", 2, 50, 30));
        return blocks;
    }

    // "Sweet Spot Builds": short power builds, then sweet-spot sets that climb
    // a little. One hour.
    private static List<Block> sweetSpotBuildsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 9, 45, 65));
        blocks.addAll(repeat(5, secs("Anspurung", 10, 80), secs("Anspurung", 10, 90),
            secs("Anspurung", 10, 100), block("Erholung", 1, 60)));
        blocks.add(block("Ausdauer", 4, 75));
        blocks.addAll(repeat(3, block("Sweet Spot", 2, 87), block("Sweet Spot", 2, 91),
            block("Sweet Spot", 2, 95), block("Erholung", 3, 60)));
        blocks.add(block("Sweet Spot", 2, 88));
        blocks.add(block("Sweet Spot", 2, 93));
        blocks.add(block("Sweet Spot", 2, 97));
        blocks.add(block("Erholung", 3, 60));
        blocks.add(ramp("Ausrollen", 210_000L, 55, 45));
        return blocks;
    }

    // "8/6/4min Threshold": climbing one-minute steps, short surges, then long
    // threshold efforts. One hour.
    private static List<Block> threshold864Blocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 7, 45, 65));
        blocks.addAll(repeat(3, block("Ausdauer", 1, 70), block("Tempo", 1, 80),
            block("Schwelle", 1, 90), block("Erholung", 1, 50)));
        blocks.add(secs("Anspurung", 20, 80));
        blocks.add(secs("Anspurung", 20, 90));
        blocks.add(secs("Anspurung", 20, 100));
        blocks.add(block("Erholung", 1, 50));
        blocks.add(secs("Anspurung", 20, 90));
        blocks.add(secs("Anspurung", 20, 100));
        blocks.add(secs("Anspurung", 20, 110));
        blocks.add(block("Erholung", 1, 50));
        blocks.add(secs("Anspurung", 20, 100));
        blocks.add(secs("Anspurung", 20, 110));
        blocks.add(secs("Anspurung", 20, 120));
        blocks.add(block("Erholung", 1, 50));
        blocks.add(block("Erholung", 4, 55));
        blocks.add(block("Schwelle", 8, 95));
        blocks.add(block("Erholung", 4, 55));
        blocks.add(block("Schwelle", 6, 100));
        blocks.add(block("Erholung", 4, 55));
        blocks.add(block("Schwelle", 4, 105));
        blocks.add(ramp("Ausrollen", 5, 55, 45));
        return blocks;
    }

    // "Cruise Intervals": sustained cruise blocks, each preceded by a hard
    // Zone 5 burst. 54.5 minutes.
    private static List<Block> cruiseIntervalsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 45, 75));
        blocks.addAll(repeat(5, secs("Anspurung", 30, 65), secs("Ausdauer", 30, 89)));
        blocks.add(block("Erholung", 3, 50));
        for (int i = 0; i < 3; i++) {
            blocks.add(secs("Anspurung", 30, 110));
            blocks.addAll(repeat(4, block("Schwelle", 1, 92), block("Schwelle", 1, 97)));
            blocks.add(block("Erholung", 2, 50));
        }
        blocks.add(ramp("Ausrollen", 10, 75, 45));
        return blocks;
    }

    // "FTP Boosters": a sub-threshold baseline with brief surges over FTP.
    // 28 minutes.
    private static List<Block> ftpBoostersBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 3, 35, 55));
        blocks.addAll(repeat(5, secs("Tempo", 105, 93), secs("Sprint", 15, 148)));
        blocks.add(block("Erholung", 3, 55));
        blocks.addAll(repeat(5, secs("Tempo", 105, 93), secs("Sprint", 15, 140)));
        blocks.add(ramp("Ausrollen", 2, 55, 35));
        return blocks;
    }

    // "Kirizuma": three roof-shaped sets that climb to a peak and back down,
    // then a final sprint set. 90 minutes.
    private static List<Block> kirizumaBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 70));
        blocks.add(block("Tempo", 1, 75));
        blocks.add(block("Tempo", 1, 80));
        blocks.add(secs("Erholung", 30, 50));
        blocks.add(block("Tempo", 1, 85));
        blocks.add(block("Schwelle", 1, 90));
        blocks.add(secs("Erholung", 30, 50));
        blocks.add(block("Schwelle", 1, 95));
        blocks.add(block("Schwelle", 1, 100));
        blocks.add(block("Erholung", 3, 50));
        blocks.addAll(repeat(3,
            block("Schwelle", 4, 93), block("Schwelle", 2, 98), block("Schwelle", 1, 103),
            secs("Sprint", 30, 110),
            block("Schwelle", 1, 103), block("Schwelle", 2, 98), block("Schwelle", 4, 93),
            block("Erholung", 4, 50)));
        blocks.addAll(repeat(5, block("Sprint", 1, 110), block("Erholung", 1, 50)));
        blocks.add(ramp("Ausrollen", 270_000L, 50, 25));
        return blocks;
    }

    // "Hard Starts": hard surges ahead of long descending threshold efforts,
    // mirroring a cross-country race. 58.5 minutes.
    private static List<Block> hardStartsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 45, 70));
        blocks.addAll(repeat(2, secs("Sprint", 10, 175), secs("Erholung", 50, 50)));
        blocks.add(block("Erholung", 1, 50));
        blocks.add(block("Tempo", 3, 80));
        blocks.add(block("Erholung", 1, 50));
        blocks.add(block("Schwelle", 1, 109));
        blocks.add(block("Erholung", 2, 50));
        blocks.add(block("Schwelle", 3, 100));
        blocks.add(block("Erholung", 3, 50));
        blocks.addAll(repeat(2,
            secs("Sprint", 30, 140), ramp("Schwelle", 7, 105, 91), block("Erholung", 5, 55)));
        blocks.add(secs("Sprint", 30, 140));
        blocks.add(ramp("Schwelle", 7, 105, 91));
        blocks.add(block("Erholung", 5, 50));
        return blocks;
    }

    // Recovery collection: Active Recovery and Recovery Ride With Activations.
    private static List<Block> activeRecoveryBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 24, 60));
        for (int set = 0; set < 5; set++) {
            blocks.add(block("Locker fahren", 5, 50));
            blocks.addAll(repeat(7, block("Aktivierung", 1, 65), block("Locker fahren", 1, 50)));
        }
        blocks.add(ramp("Ausrollen", 10, 60, 25));
        return blocks;
    }

    private static List<Block> recoveryActivationsBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(ramp("Aufwärmen", 10, 40, 60), block("Erholung", 5, 50)));
        blocks.addAll(repeat(6, block("Aktivierung", 1, 70), block("Erholung", 4, 50)));
        blocks.add(ramp("Ausrollen", 5, 50, 40));
        return blocks;
    }

    private static List<Block> sixByTwoVo2Blocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 9, 45, 65));
        blocks.addAll(repeat(3, block("Tempo", 1, 85), block("Erholung", 1, 55)));
        blocks.addAll(repeat(3, secs("Antritt", 40, 90), secs("Antritt", 40, 105),
            secs("Antritt", 40, 120), block("Erholung", 2, 55)));
        blocks.add(block("Erholung", 3, 55));
        blocks.addAll(repeat(6, block("VO₂max", 2, 120), block("Erholung", 2, 50)));
        blocks.add(block("Erholung", 2, 50));
        blocks.add(ramp("Ausrollen", 6, 55, 45));
        return blocks;
    }

    private static List<Block> loxBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 25, 75));
        for (int intensity : new int[]{95, 105, 115}) {
            blocks.add(secs("Antritt", 30, intensity));
            blocks.add(secs("Erholung", 30, 50));
        }
        blocks.add(block("Erholung", 2, 50));
        blocks.addAll(repeat(5, block("VO₂max", 3, 115), block("Erholung", 3, 55)));
        blocks.add(block("Sweet Spot", 10, 90));
        blocks.add(ramp("Ausrollen", 5, 90, 25));
        return blocks;
    }

    private static List<Block> vo2MaxWarmup() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 40, 75));
        blocks.addAll(repeat(3, secs("Antritt", 30, 105), secs("Erholung", 30, 65)));
        blocks.add(block("Erholung", 2, 50));
        blocks.addAll(repeat(2, secs("Sprint", 10, 150), secs("Erholung", 50, 65)));
        blocks.add(block("Erholung", 3, 50));
        return blocks;
    }

    private static List<Block> vo2Max4020Blocks() {
        List<Block> blocks = vo2MaxWarmup();
        List<Block> set = repeat(4, secs("VO₂max", 40, 115), secs("Locker fahren", 20, 65));
        blocks.addAll(set);
        for (int i = 1; i < 4; i++) {
            blocks.add(block("Erholung", 4, 50));
            blocks.addAll(set);
        }
        blocks.add(ramp("Ausrollen", 5, 65, 40));
        return blocks;
    }

    private static List<Block> gannaBlocks() {
        return List.of(ramp("Aufwärmen", 8, 50, 75),
            secs("Antritt", 30, 115), secs("Erholung", 30, 55),
            secs("Antritt", 30, 115), secs("Erholung", 30, 55), block("Erholung", 2, 55),
            block("VO₂max", 2, 120), block("Erholung", 3, 55),
            block("VO₂max", 3, 115), block("Erholung", 4, 55),
            block("VO₂max", 4, 110), block("Erholung", 5, 55),
            block("VO₂max", 3, 115), block("Erholung", 4, 55),
            block("VO₂max", 2, 120), block("Erholung", 3, 55), ramp("Ausrollen", 5, 55, 35));
    }

    private static List<Block> fortyTwentiesBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(block("Aufwärmen", 3, 50));
        blocks.addAll(repeat(4, secs("Sprint", 10, 175), secs("Erholung", 50, 50)));
        blocks.addAll(List.of(block("Grundlage", 3, 70), block("Erholung", 2, 50),
            block("Sweet Spot", 5, 90), block("Erholung", 3, 50)));
        for (int recoverySeconds : new int[]{30, 20, 20}) {
            blocks.addAll(repeat(5, secs("VO₂max", 40, 109), secs("Locker fahren", recoverySeconds, 55)));
            blocks.add(block("Erholung", 5, 50));
        }
        return blocks;
    }

    private static List<Block> highCadenceRecoveryBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(ramp("Aufwärmen", 7, 30, 60),
            block("100 U/min", 2, 60), block("100 U/min", 2, 67), block("100 U/min", 2, 72),
            block("Erholung", 5, 50)));
        blocks.addAll(repeat(5, block("100 U/min", 1, 70), block("90 U/min", 1, 50)));
        blocks.add(block("Erholung", 5, 50));
        blocks.addAll(repeat(5, secs("100 U/min", 30, 70), secs("90 U/min", 30, 50)));
        blocks.add(ramp("Ausrollen", 7, 50, 40));
        return blocks;
    }

    private static List<Block> variedTempoBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(block("Aufwärmen", 3, 50));
        blocks.addAll(repeat(4, secs("Sprint", 10, 180), secs("Erholung", 50, 50)));
        blocks.addAll(List.of(block("Grundlage", 3, 70), block("Erholung", 2, 50),
            block("Sweet Spot", 5, 90), block("Erholung", 3, 50),
            block("Tempo (95 U/min)", 5, 89), block("Tempo (90 U/min)", 5, 77),
            block("Tempo (95 U/min)", 5, 89), block("Erholung", 5, 50),
            block("Tempo (95 U/min)", 5, 77), block("Tempo (90 U/min)", 5, 82),
            block("Tempo (95 U/min)", 5, 89), ramp("Ausrollen", 5, 75, 50)));
        return blocks;
    }

    private static List<Block> sweetSpotAnchorBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(ramp("Aufwärmen", 10, 45, 70),
            block("Tempo", 2, 80), block("Erholung", 1, 55)));
        Block effort = block("Sweet Spot", 10, 92);
        blocks.addAll(repeat(3, effort, block("Erholung", 3, 60)));
        blocks.add(effort);
        blocks.add(ramp("Ausrollen", 8, 65, 45));
        return blocks;
    }

    private static List<Block> vo2MaxThreeByThreeBlocks() {
        List<Block> blocks = vo2MaxWarmup();
        blocks.addAll(repeat(3, block("VO₂max", 3, 115), block("Erholung", 3, 65)));
        blocks.add(ramp("Ausrollen", 5, 65, 40));
        return blocks;
    }

    private static List<Block> funSprintsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 3, 35, 55));
        Block sprint = secs("Sprint", 10, 225);
        Block tempo = secs("Tempo", 160, 88);
        blocks.addAll(repeat(3, sprint, tempo, sprint, secs("Erholung", 150, 55)));
        blocks.addAll(List.of(sprint, tempo, sprint, ramp("Ausrollen", 2, 55, 35)));
        return blocks;
    }

    private static List<Block> sprintBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 25, 75));
        blocks.addAll(repeat(3, block("Grundlage", 1, 75), block("Erholung", 1, 50)));
        blocks.add(block("Tempo", 5, 81));
        blocks.addAll(repeat(10, secs("Sprint", 20, 200), block("Grundlage (90 U/min)", 3, 75)));
        blocks.add(ramp("Ausrollen", 340_000L, 75, 25));
        return blocks;
    }

    private static List<Block> renewalBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 5, 25, 50));
        for (int minutes : new int[]{5, 5, 4, 3}) {
            blocks.add(block("Locker fahren (95 U/min)", minutes, 50));
            blocks.add(block("Aktivierung (100 U/min)", 1, 60));
            blocks.add(ramp("Aktivierung", 30_000L, 60, 70));
        }
        blocks.add(ramp("Ausrollen", 2, 50, 25));
        return blocks;
    }

    private static List<Block> legActivatorBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 40, 60));
        blocks.add(block("Locker fahren", 5, 50));
        blocks.addAll(repeat(6, secs("Aktivierung (110 U/min)", 30, 72), block("Erholung (85 U/min)", 4, 50)));
        blocks.add(ramp("Ausrollen", 5, 50, 40));
        return blocks;
    }

    private static List<Block> enduranceMarathonBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 10, 45, 70));
        Block effort = block("Grundlage", 10, 70);
        blocks.addAll(repeat(5, effort, block("Erholung", 3, 50)));
        blocks.add(effort);
        blocks.add(ramp("Ausrollen", 8, 65, 45));
        return blocks;
    }

    private static List<Block> overUndersFourBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(block("Aufwärmen", 3, 60), block("Grundlage", 2, 70),
            block("Tempo", 2, 80), block("Sweet Spot", 2, 90)));
        blocks.addAll(repeat(3, secs("Locker fahren", 30, 50), secs("Antritt", 30, 110)));
        blocks.add(block("Erholung", 1, 50));
        int[] efforts = {105, 110, 115, 120};
        for (int i = 0; i < efforts.length; i++) {
            blocks.addAll(repeat(4, secs("Über Schwelle", 30, efforts[i]), secs("Unter Schwelle", 30, 85)));
            if (i < efforts.length - 1) blocks.add(block("Erholung", 2, 50));
        }
        blocks.add(secs("Ausrollen", 270, 50));
        return blocks;
    }

    private static List<Block> thresholdForgeBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(ramp("Aufwärmen", 10, 45, 70), block("Tempo", 2, 85),
            block("Erholung", 2, 55)));
        blocks.addAll(repeat(4, block("Schwelle", 10, 98), block("Erholung", 3, 60)));
        blocks.add(ramp("Ausrollen", 6, 65, 45));
        return blocks;
    }

    private static List<Block> vo2BlastBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(ramp("Aufwärmen", 10, 50, 80), block("Einrollen", 3, 60)));
        for (int percent = 104; percent <= 114; percent += 2) {
            blocks.add(block("VO₂max", 2, percent));
            if (percent < 114) blocks.add(block("Erholung", 3, 65));
        }
        blocks.add(ramp("Ausrollen", 5, 65, 50));
        return blocks;
    }

    private static List<Block> vo2ThreeAndTwoBlocks() {
        List<Block> blocks = new ArrayList<>(List.of(ramp("Aufwärmen", 10, 50, 75),
            block("Schwelle", 5, 98), block("Erholung", 5, 55)));
        blocks.addAll(repeat(3, block("VO₂max", 3, 106), block("Erholung", 3, 55)));
        blocks.add(block("Erholung", 2, 55));
        for (int percent : new int[]{118, 119, 119, 118}) {
            blocks.add(block("VO₂max", 2, percent));
            blocks.add(block("Erholung", 4, 55));
        }
        blocks.add(ramp("Ausrollen", 10, 75, 50));
        return blocks;
    }

    private static List<Block> anaerobicBlastsBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(block("Aufwärmen", 3, 55));
        Block sprint = secs("Sprint", 30, 225);
        blocks.addAll(repeat(5, sprint, secs("Erholung", 210, 55)));
        blocks.addAll(List.of(sprint, secs("Erholung", 90, 55), block("Ausrollen", 1, 55)));
        return blocks;
    }

    private static List<Block> microburstBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(block("Aufwärmen", 3, 60));
        blocks.addAll(List.of(block("Grundlage", 1, 70), block("Tempo", 1, 80), block("Sweet Spot", 1, 90),
            block("Grundlage", 1, 60), block("Grundlage", 1, 70), block("Tempo", 1, 80),
            block("Sweet Spot", 1, 90), block("Locker fahren", 1, 50)));
        blocks.addAll(repeat(3, secs("Antritt", 30, 110), secs("Locker fahren", 30, 50)));
        blocks.add(block("Erholung", 2, 50));
        blocks.addAll(repeat(8, secs("Antritt", 10, 150), secs("Locker fahren", 20, 50)));
        blocks.add(secs("Erholung", 150, 50));
        blocks.addAll(repeat(8, secs("Antritt", 20, 140), secs("Locker fahren", 40, 50)));
        blocks.add(secs("Erholung", 150, 50));
        blocks.addAll(repeat(8, secs("Antritt", 30, 130), block("Locker fahren", 1, 50)));
        blocks.add(block("Ausrollen", 2, 55));
        return blocks;
    }

    private static List<Block> controlTheBurnBlocks() {
        Block recovery = secs("Locker fahren", 20, 60);
        return List.of(ramp("Aufwärmen", 3, 65, 80), recovery,
            block("Tempo", 2, 80), recovery, ramp("Tempo", 2, 82, 88), recovery,
            block("Sweet Spot", 1, 90), recovery, ramp("Schwelle", 90_000L, 92, 98), recovery,
            secs("Über Schwelle", 30, 102), recovery, ramp("Über Schwelle", 1, 104, 108), recovery,
            secs("Antritt", 15, 110), ramp("Ausrollen", 105_000L, 70, 65));
    }

    private static List<Block> makeItStingBlocks() {
        List<Block> blocks = repeat(3, block("Einrollen", 1, 60), block("Grundlage", 1, 70));
        blocks.add(secs("Erholung", 90, 55));
        blocks.addAll(repeat(8, secs("Sprint", 20, 165), secs("Locker fahren", 40, 55)));
        return blocks;
    }

    private static List<Block> briskBurnBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 2, 65, 80));
        Block tempo = block("Tempo (80 U/min)", 1, 78);
        blocks.addAll(repeat(3, secs("Tempo", 40, 88), secs("Grundlage", 20, 72)));
        blocks.add(tempo);
        blocks.addAll(repeat(3, secs("Sweet Spot", 30, 92), secs("Grundlage", 30, 72)));
        blocks.add(tempo);
        blocks.addAll(repeat(3, secs("Schwelle", 20, 96), secs("Grundlage", 40, 72)));
        Block sprint = secs("Antritt", 10, 125);
        blocks.addAll(repeat(2, sprint, secs("Grundlage", 50, 72)));
        blocks.add(sprint);
        blocks.add(ramp("Ausrollen", 50_000L, 70, 65));
        return blocks;
    }

    private static List<Block> atOversBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen (85 U/min)", 5, 25, 75));
        for (int i = 0; i < 5; i++) {
            blocks.add(secs("Schwelle (90 U/min)", 180 - i * 30, 100));
            blocks.add(secs("Antritt (110 U/min)", 30, 125 - i * 5));
        }
        blocks.add(ramp("Ausrollen", 150_000L, 50, 25));
        return blocks;
    }

    private static List<Block> speedSurgeBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen (80 U/min)", 5, 50, 70));
        blocks.addAll(repeat(10, secs("Antritt (95 U/min)", 30, 110), block("Erholung (80 U/min)", 1, 50)));
        blocks.add(ramp("Ausrollen", 5, 50, 40));
        return blocks;
    }

    private static List<Block> terrainTonerBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen (80 U/min)", 5, 50, 70));
        blocks.addAll(repeat(4, block("Tempo (90 U/min)", 2, 85), block("Grundlage (85 U/min)", 2, 65)));
        blocks.add(ramp("Ausrollen", 5, 65, 50));
        return blocks;
    }

    private static List<Block> emilysShortMixBlocks() {
        List<Block> blocks = new ArrayList<>();
        blocks.add(ramp("Aufwärmen", 3, 45, 85));
        for (int minutes = 1; minutes <= 3; minutes++) {
            blocks.add(block("Tempo", 3, 85));
            blocks.add(block("Schwelle", minutes, 100));
            blocks.add(block("VO₂max", minutes, 115));
            if (minutes < 3) blocks.add(secs("Grundlage", 90, 75));
        }
        blocks.add(ramp("Ausrollen", 3, 75, 40));
        return blocks;
    }

    enum Hint { NONE, MORE, LESS }

    record BlockResult(int target, Integer average, long measured, long inRange) {}

    record Summary(int ftp, List<BlockResult> blocks) {
        Summary {
            blocks = List.copyOf(blocks);
        }

        String encode() {
            StringBuilder result = new StringBuilder().append(ftp);
            for (var block : blocks) {
                result.append(';').append(block.target()).append(',')
                    .append(block.average() == null ? "" : block.average()).append(',')
                    .append(block.measured()).append(',').append(block.inRange());
            }
            return result.toString();
        }

        static Summary decode(String encoded, Plan plan) {
            if (encoded == null) return null;
            String[] parts = encoded.split(";");
            if (parts.length != plan.blocks().size() + 1) return null;
            try {
                int ftp = Integer.parseInt(parts[0]);
                if (ftp <= 0) return null;
                List<BlockResult> blocks = new ArrayList<>();
                for (int i = 1; i < parts.length; i++) {
                    String[] values = parts[i].split(",", -1);
                    if (values.length != 4) return null;
                    int target = Integer.parseInt(values[0]);
                    Integer average = values[1].isEmpty() ? null : Integer.valueOf(values[1]);
                    long measured = Long.parseLong(values[2]);
                    long inRange = Long.parseLong(values[3]);
                    if (target <= 0 || measured < 0 || measured > plan.blocks().get(i - 1).millis()
                            || inRange < 0 || inRange > measured || (average == null) != (measured == 0)) return null;
                    blocks.add(new BlockResult(target, average, measured, inRange));
                }
                return new Summary(ftp, blocks);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }

    static final class Session {
        private static final long SETTLE_MS = 8_000;
        private static final long SHOW_HINT_MS = 6_000;
        private static final long CLEAR_HINT_MS = 2_000;
        final Plan plan;
        final int ftp;
        private final long[] ends, measured, inRange, wattMillis;
        private int index;
        private long elapsed;
        private Hint hint = Hint.NONE;
        private Hint pending = Hint.NONE;
        private long pendingSince;
        private long feedbackAfter = SETTLE_MS;

        Session(Plan plan, int ftp) {
            this.plan = plan;
            this.ftp = ftp;
            int count = plan.blocks().size();
            ends = new long[count];
            measured = new long[count];
            inRange = new long[count];
            wattMillis = new long[count];
            long end = 0;
            for (int i = 0; i < count; i++) ends[i] = end += plan.blocks().get(i).millis();
        }

        int index() { return index; }
        long duration() { return ends[ends.length - 1]; }
        long remaining() { return ends[index] - elapsed; }
        long totalRemaining() { return duration() - elapsed; }
        Hint hint() { return hint; }

        void resetHint() {
            hint = Hint.NONE;
            pending = Hint.NONE;
            pendingSince = elapsed;
            feedbackAfter = elapsed + SETTLE_MS;
        }

        boolean advance(long end, long measurementMs, Integer watts, Integer smoothed) {
            end = Math.min(end, duration());
            long lastMeasured = Math.max(elapsed, end - measurementMs);
            int previousIndex = index;
            while (elapsed < end) {
                long blockEnd = Math.min(end, ends[index]);
                long sampleTime = Math.max(0, blockEnd - Math.max(elapsed, lastMeasured));
                if (watts != null && sampleTime > 0) {
                    measured[index] += sampleTime;
                    wattMillis[index] += watts * sampleTime;
                    if (direction(watts, target(index)) == Hint.NONE) inRange[index] += sampleTime;
                }
                elapsed = blockEnd;
                if (elapsed == ends[index] && index + 1 < ends.length) index++;
            }
            if (index != previousIndex || smoothed == null) resetHint();
            else updateHint(smoothed);
            return index != previousIndex;
        }

        private int target(int block) { return plan.blocks().get(block).watts(ftp); }

        private static Hint direction(int watts, int target) {
            double tolerance = Math.max(10, target * 0.1);
            if (watts < target - tolerance) return Hint.MORE;
            if (watts > target + tolerance) return Hint.LESS;
            return Hint.NONE;
        }

        private void updateHint(int watts) {
            if (elapsed < feedbackAfter) return;
            Hint wanted = direction(watts, target(index));
            if (wanted != pending) {
                pending = wanted;
                pendingSince = elapsed;
            }
            if (wanted != Hint.NONE && wanted != hint) hint = Hint.NONE;
            if (wanted != hint && elapsed - pendingSince >= (wanted == Hint.NONE ? CLEAR_HINT_MS : SHOW_HINT_MS)) {
                hint = wanted;
            }
        }

        Summary summary() {
            List<BlockResult> results = new ArrayList<>();
            for (int i = 0; i < ends.length; i++) {
                Integer average = measured[i] == 0 ? null : (int) Math.round(wattMillis[i] / (double) measured[i]);
                results.add(new BlockResult(target(i), average, measured[i], inRange[i]));
            }
            return new Summary(ftp, results);
        }
    }

    private Workout() {}
}

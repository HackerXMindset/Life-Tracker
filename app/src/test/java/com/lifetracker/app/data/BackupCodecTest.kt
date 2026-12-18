package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupCodecTest {
    private val entries = listOf(
        EntryEntity(1, "2026-10-04", 540, 660, "Study", "Polity \"revision\"", "Chapter 3\nline two"),
        EntryEntity(2, "2026-10-04", 700, null, "Event", "Moved to Delhi", ""),
        EntryEntity(7, "2026-10-05", 0, 480, "Sleep", "Sleep", "ünïcode ✓"),
    )

    private val full = BackupData(
        version = BackupCodec.FORMAT_VERSION,
        exportedAt = "2026-10-07T09:00:00",
        entries = entries,
        habits = listOf(
            HabitEntity("h1", "Maths", "target", "Self Study", 4281648985L, 2, 0, "Hours", 2.0, 1.0, false, -1, 0, "2026-10-03", false, 3, """{"id":"h1","x":"q\"uote"}"""),
        ),
        completions = listOf(
            CompletionEntity("h1", "2026-10-04", 1.5, null),
            CompletionEntity("h1", "2026-10-05", 2.0, 780, "480,780", "s1,s2"),
        ),
        categories = listOf(CategoryEntity("c1", "Self Study", 4281648985L, 5)),
        todoTags = listOf(TodoTagEntity("p1", "Physics", 4287532691L, "project", 1)),
        todos = listOf(
            TodoEntity("t1", "Physics\nDo:", false, "2026-10-09", 540, 90, 3, "p1", "2026-10-03T22:46:25", null, "{}"),
            TodoEntity("t2", "Plain", true, null, null, null, 0, "", "2026-10-03T22:46:25", "2026-10-04T10:00:00", "{}"),
        ),
        notes = listOf(NoteEntity("n1", "h1", "2026-09-29", 0, "No note", null, "2026-09-29T15:00:40")),
        imported = listOf(ImportedItemEntity("streak-focus", "abc", 7)),
        meals = listOf(
            MealEntity("m1", "2026-10-04", 752, "breakfast", "Chole kulche", 100.0, 650.0, 100.0, 18.0, 21.0, "ont", "{\"a\":1}"),
            MealEntity(
                "m2", "2026-10-05", 800, "lunch", "Banana", 120.0, 89.0, 22.8, 0.3, 1.1, "app", "", "a:banana", 2.6, 12.2, 1.0, 0.1, 0.0, 0.1,
                0.0, "0.077,0.028,0.068,0.05,0.017,0.058,0.028,0.009,0.047", "vit-b6=0.367;vit-c=8.7",
            ),
        ),
        foods = listOf(
            FoodEntity("m:1", "Maa's dal", 120.0, 7.0, 18.0, 2.5, fiber100 = 4.0, sodium100 = 300.0, portionKind = "cup", portionGrams = 200.0, category = "legume", createdMs = 5L),
            FoodEntity("m:2", "Old shake", 90.0, 18.0, 4.0, 1.0, liquid = true, deletedMs = 9L),
        ),
        nutrients = listOf(
            NutrientEntity("vit-b9", "Vitamin B9 (folate)", "µg", NutrientGroup.VITAMIN, 400.0, hidden = false, builtIn = true, sortOrder = 11),
            NutrientEntity("n-12ab34cd", "Omega \"3\"", "g", NutrientGroup.OTHER, 0.0, hidden = true, builtIn = false, sortOrder = 24),
        ),
        foodNutrients = listOf(FoodNutrientEntity("a:banana", "vit-b9", 20.0), FoodNutrientEntity("m:1", "n-12ab34cd", 0.5)),
        supplements = listOf(
            SupplementEntity("s1", "Vitamin D3", "1000 IU", 480, 0b0101010, 1, "2026-10-01", "", 1),
            SupplementEntity("s2", "Iron \"gentle\"", "", -1, 0, 3, "2026-10-02", "2026-12-01", 0, true),
        ),
        foodTrackers = listOf(
            FoodTrackerEntity("t:1", "Head\"ache\"", "\uD83E\uDD15", 0xFFB83A3AL, 0),
            FoodTrackerEntity("t:2", "Tea", "cup", 0xFFC28410L, 1, true),
        ),
        trackerEvents = listOf(TrackerEventEntity("e:1", "t:1", "2026-10-05", 845, "after \"lunch\""), TrackerEventEntity("e:2", "t:2", "2026-10-05", 600)),
        supplementTaken = listOf(SupplementTakenEntity("s1", "2026-10-05", 485)),
        weights = listOf(WeightEntity("2026-10-01", 71.4), WeightEntity("2026-10-08", 70.9)),
        fasts = listOf(FastEntity("f1", 1_760_000_000_000L, 1_760_060_000_000L, 16)),
        batches = listOf(BatchEntity("b:1", "Chicken \"and\" rice", SavedMealItems.encode(listOf(SavedMealItem("a:rice", "Rice", 300.0, 130.0, 2.7, 28.0, 0.3))), 5L, 900.0, 450.0, 3)),
        mealPlans = listOf(MealPlanEntity("p:1", "Study day", breakfast = SavedMealItems.encode(listOf(SavedMealItem("a:banana", "Banana", 120.0, 89.0, 1.1, 22.8, 0.3))), createdMs = 6L)),
        foodFavourites = listOf(FoodFavouriteEntity("a:banana", 7L), FoodFavouriteEntity("m:1", 8L)),
        savedMeals = listOf(
            SavedMealEntity("s1", "Usual breakfast", SavedMealItems.encode(listOf(SavedMealItem("a:banana", "Banana", 120.0, 89.0, 1.1, 22.8, 0.3))), 0xFFC28410L, 3L),
        ),
        foodGoals = listOf(FoodGoalEntity("2026-10-04", 2672.88, 399.47, 73.97, 99.86)),
        water = listOf(WaterEntity("2026-10-07", 1250)),
        activityTypes = listOf(
            ActivityTypeEntity("Study", "Study", 0xFF17785AL, 480, 0, false, 2),
            ActivityTypeEntity("c-abc", "Reading \"fiction\"", 0xFFD6457FL, 90, 1, true, 8),
        ),
        moneyCategories = listOf(
            MoneyCategoryEntity("x-food", "Food", 0xFFC28410L, KIND_EXPENSE, 0, false, "utensils"),
            MoneyCategoryEntity("c-1", "Chai \"time\"", 0xFF2E9E6BL, KIND_INCOME, 3, true),
        ),
        moneyItems = listOf(
            MoneyItemEntity("i1", "Rent", KIND_EXPENSE, "x-bills", 8000.0, MoneyItemEntity.MONTHLY, 5, "2026-09-01", "", "2026-10", false, 0),
            MoneyItemEntity("i2", "Lassi", KIND_EXPENSE, "x-food", 40.5, MoneyItemEntity.OFTEN, 0, "", "", "", false, 1),
        ),
        moneyEntries = listOf(
            MoneyEntryEntity("auto|i1|2026-10", "2026-10-05", KIND_EXPENSE, "x-bills", "Rent", 8000.0, "", "i1"),
            MoneyEntryEntity("e1", "2026-10-07", KIND_INCOME, "i-pocket", "Pocket \"money\"", 5000.0, "line\ntwo", "", person = "Max"),
            MoneyEntryEntity("e2", "2026-10-08", KIND_EXPENSE, "x-food", "Dinner", 900.0, "", "", SOURCE_OTHER, "Maa"),
        ),
        usageSessions = listOf(
            UsageSessionEntity(UsageSessionEntity.idFor("com.a", 1_760_000_000_000L), "com.a", 1_760_000_000_000L, 1_760_000_060_000L),
            UsageSessionEntity(UsageSessionEntity.idFor("com.b.c", 1_760_000_100_000L), "com.b.c", 1_760_000_100_000L, 1_760_000_400_000L),
        ),
        usageApps = listOf(
            UsageAppEntity("com.a", "Anki \"cards\"", "Study", false),
            UsageAppEntity("com.b.c", "Launcher", "", true),
        ),
        calls = listOf(
            CallEntity(CallStats.idFor(1_760_000_000_000L, "+91 98765 43210"), "+91 98765 43210", "Mom \"home\"", CallStats.INCOMING, 1_760_000_000_000L, 725),
            CallEntity(CallStats.idFor(1_760_000_500_000L, ""), "", "", CallStats.MISSED, 1_760_000_500_000L, 0),
        ),
        chargeSessions = listOf(
            ChargeSessionEntity("1760001000000", 1_760_001_000_000L, 1_760_004_600_000L, 34, 88, ChargeStats.PLUG_AC, ChargeStats.WALL, 5, 5, 9_000L, 20_000L, false),
            ChargeSessionEntity("1760010000000", 1_760_010_000_000L, 1_760_010_000_000L, 12, 12, ChargeStats.PLUG_USB, "", 1, 0, 0L, 4_000L, true),
        ),
        stepDays = listOf(
            StepDayEntity("2026-10-08", 8123, StepStats.HEALTH_CONNECT),
            StepDayEntity("2026-10-09", 412, StepStats.SENSOR),
        ),
        sleepNights = listOf(
            SleepNightEntity("2026-10-09", 1_760_000_000_000L, 1_760_026_000_000L, SleepStats.ESTIMATE),
            SleepNightEntity("2026-10-08", 1_759_900_000_000L, 1_759_925_000_000L, SleepStats.MANUAL),
            SleepNightEntity("2026-10-07", 1_759_800_000_000L, 1_759_833_000_000L, SleepStats.HEALTH_CONNECT, 547, "deep 2h 40m, light 4h 26m, REM 2h 01m, woke 3 times"),
        ),
        places = listOf(
            PlaceEntity("p1", "Central \"Library\"", "study", 28.6139, 77.2090, 150, false, 1_760_000_000_000L),
            PlaceEntity(
                "p2", "Old gym", "gym", -33.8688, 151.2093, 100, true, 1_760_000_500_000L,
                pauseHere = true, pauseWifi = "Home Wi-Fi\nGym, guest", pauseMotionless = true, heartbeatMin = 30, entryDelaySec = 45,
                polygon = "-33.868800,151.209300;-33.868900,151.209500;-33.868700,151.209600", deletedMs = 1_760_100_000_000L,
            ),
        ),
        placeVisits = listOf(
            PlaceVisitEntity("v1760000000000", "p1", 1_760_000_000_000L, 1_760_003_600_000L, 28.6139, 77.2090, "geofence", false, false, 82),
            PlaceVisitEntity("v1760010000000", "", 1_760_010_000_000L, 1_760_010_000_000L, 28.7, 77.3, "stop", true, true),
        ),
        trips = listOf(
            TripEntity("t1760003600000", 1_760_003_600_000L, 1_760_004_800_000L, "p1", "", 4450, 26, 31, "IN_VEHICLE=595000,WALKING=30000", "auto", "you"),
            TripEntity("t1760020000000", 1_760_020_000_000L, 1_760_020_600_000L, "", "p2", 800, 5, 7, "", "walk", "auto", deletedMs = 1_760_030_000_000L),
        ),
        tripPoints = listOf(
            TripPointEntity("t1760003600000", 1_760_003_600_000L, 28.61, 77.21, 15f),
            TripPointEntity("t1760003600000", 1_760_003_630_000L, 28.6122, 77.2101, 12.5f, 123_456L),
            TripPointEntity("t1760020000000", 1_760_020_000_000L, 28.7, 77.3, 8f),
        ),
        rawFixes = listOf(
            RawFixEntity(1_760_000_000_000L, 28.610123, 77.209456, 12f, 1.25f),
            RawFixEntity(1_760_000_030_000L, 28.610200, 77.209400, 9f, 0f),
            RawFixEntity(1_760_000_090_500L, 28.609900, 77.209800, 30f),
            RawFixEntity(1_760_200_000_000L, -33.868800, 151.209300, 5f, 27.5f),
            RawFixEntity(
                1_760_200_005_000L, -33.868700, 151.209400, 6f, 3.5f,
                bearing = 92f, altitude = 211.5, battery = 64, steps = 98_765L, source = FixSource.GPS, profileId = "pr1",
            ),
            RawFixEntity(1_760_200_010_000L, -33.868600, 151.209500, 7f, source = FixSource.OLD_TRIP, steps = 5L),
        ),
        tripEdits = listOf(
            TripEditEntity("e1", TripEditKind.MERGE, 1_760_004_800_000L, 1_760_005_000_000L, 1_760_300_000_000L),
            TripEditEntity("e2", TripEditKind.SPLIT, 1_760_020_300_000L, 0L, 1_760_300_000_100L, undoneMs = 1_760_300_500_000L),
        ),
        pointNotes = listOf(
            PointNoteEntity(1_760_200_005_000L, "Waited for \"the\" bus", 1_760_300_000_200L),
            PointNoteEntity(1_760_200_010_000L, "", 1_760_300_000_300L),
        ),
        trackingProfiles = listOf(
            TrackingProfileEntity(
                "pr1", "Driving", ProfileCondition.SPEED_ABOVE, conditionNumber = 25.0, intervalSec = 2, minMoveM = 0,
                accuracyMode = "high", priority = 5, activateDelaySec = 10, deactivateDelaySec = 60, createdMs = 1_760_000_000_000L,
            ),
            TrackingProfileEntity(
                "pr2", "Home Wi-Fi", ProfileCondition.WIFI_NAMED, conditionText = "Home, 5G", intervalSec = 300, minMoveM = 20,
                enabled = false, deletedAt = 1_760_300_000_000L, createdMs = 1_760_000_100_000L,
            ),
        ),
        usageCombos = listOf(
            UsageComboEntity("c1", "Study", "com.openai.chatgpt,xyz.penpencil.physicswala", "Study", 1_760_300_000_002L),
            UsageComboEntity("c2", "Say \"hi\" & more", "a,b", "", 0L),
        ),
        usageStates = listOf(
            UsageStateEntity("off|1760000000000", "off", 1_760_000_000_000L, 1_760_001_000_000L),
            UsageStateEntity("shutdown|1760005000000", "shutdown", 1_760_005_000_000L, 1_760_009_000_000L),
        ),
        timelineEdits = listOf(
            TimelineEditEntity("call", "1760000000000|98765", 1_760_000_100_000L, 1_760_000_900_000L, "Study", false, 1_760_300_000_000L, "Call with \"Mom\""),
            TimelineEditEntity("visit", "v1", -1L, -1L, "", true, 1_760_300_000_001L, "Home"),
        ),
        focusSessions = listOf(
            FocusSessionEntity("f1", "h1", 25, 1500, true, 1_760_000_000_000L, true, "Deep \"work\""),
            FocusSessionEntity("f2", "", 0, 95, false, 1_760_100_000_000L),
        ),
    )

    @Test
    fun roundTripKeepsEveryField() {
        val back = BackupCodec.decode(BackupCodec.encode(full))
        assertEquals(full, back)
    }

    @Test
    fun deletedAndClearedTimesSurviveTheRoundTrip() {
        val data = full.copy(
            habits = full.habits.map { it.copy(deletedAt = 1_760_000_000_000L, clearedAt = 1_760_000_500_000L) },
            notes = full.notes.map { it.copy(deletedAt = 1_760_000_100_000L) },
        )
        val back = BackupCodec.decode(BackupCodec.encode(data))
        assertEquals(1_760_000_000_000L, back.habits.single().deletedAt)
        assertEquals(1_760_000_500_000L, back.habits.single().clearedAt)
        assertEquals(1_760_000_100_000L, back.notes.single().deletedAt)
        // Left out when zero, and read back as zero by an older file.
        val plain = BackupCodec.decode(BackupCodec.encode(full))
        assertEquals(0L, plain.habits.single().deletedAt)
        assertEquals(0L, plain.notes.single().deletedAt)
    }

    @Test
    fun momentKeepsNullEndTime() {
        val back = BackupCodec.decode(BackupCodec.encode(full))
        assertNull(back.entries[1].endMinute)
    }

    @Test
    fun emptyBackupIsValid() {
        val back = BackupCodec.decode(BackupCodec.encode(BackupData(2, "x", emptyList())))
        assertTrue(back.isEmpty)
    }

    @Test
    fun versionOneBackupsStillLoad() {
        val v1 = """{"app":"life-tracker","version":1,"exportedAt":"x","entries":[
            {"id":1,"date":"2026-10-04","startMinute":540,"endMinute":660,"category":"Study","title":"A","note":""}]}"""
        val back = BackupCodec.decode(v1)
        assertEquals(1, back.version)
        assertEquals(1, back.entries.size)
        assertTrue(back.habits.isEmpty())
        assertTrue(back.todos.isEmpty())
    }

    @Test
    fun versionTwoBackupsStillLoad() {
        val v2 = """{"app":"life-tracker","version":2,"exportedAt":"x","entries":[],"habits":[],"completions":[]}"""
        val back = BackupCodec.decode(v2)
        assertEquals(2, back.version)
        assertTrue(back.meals.isEmpty())
        assertTrue(back.water.isEmpty())
    }

    @Test
    fun versionThreeBackupsStillLoad() {
        val v3 = """{"app":"life-tracker","version":3,"exportedAt":"x","entries":[],"meals":[],"water":[]}"""
        val back = BackupCodec.decode(v3)
        assertEquals(3, back.version)
        assertTrue(back.activityTypes.isEmpty())
    }

    @Test
    fun versionFourBackupsStillLoad() {
        val v4 = """{"app":"life-tracker","version":4,"exportedAt":"x","entries":[],"activityTypes":[]}"""
        val back = BackupCodec.decode(v4)
        assertEquals(4, back.version)
        assertTrue(back.moneyEntries.isEmpty())
        assertTrue(back.moneyItems.isEmpty())
    }

    @Test
    fun versionFiveBackupsStillLoad() {
        val v5 = """{"app":"life-tracker","version":5,"exportedAt":"x","entries":[],"moneyItems":[]}"""
        val back = BackupCodec.decode(v5)
        assertEquals(5, back.version)
        assertTrue(back.usageSessions.isEmpty())
        assertTrue(back.usageApps.isEmpty())
    }

    @Test
    fun versionSixBackupsStillLoad() {
        val v6 = """{"app":"life-tracker","version":6,"exportedAt":"x","entries":[],"usageSessions":[]}"""
        val back = BackupCodec.decode(v6)
        assertEquals(6, back.version)
        assertTrue(back.calls.isEmpty())
    }

    @Test
    fun versionSevenBackupsStillLoad() {
        val v7 = """{"app":"life-tracker","version":7,"exportedAt":"x","entries":[],"calls":[]}"""
        val back = BackupCodec.decode(v7)
        assertEquals(7, back.version)
        assertTrue(back.chargeSessions.isEmpty())
    }

    @Test
    fun versionEightBackupsStillLoad() {
        val v8 = """{"app":"life-tracker","version":8,"exportedAt":"x","entries":[],"chargeSessions":[]}"""
        val back = BackupCodec.decode(v8)
        assertEquals(8, back.version)
        assertTrue(back.stepDays.isEmpty())
        assertTrue(back.sleepNights.isEmpty())
    }

    @Test
    fun versionNineBackupsStillLoad() {
        val v9 = """{"app":"life-tracker","version":9,"exportedAt":"x","entries":[],"stepDays":[],"sleepNights":[]}"""
        val back = BackupCodec.decode(v9)
        assertEquals(9, back.version)
        assertTrue(back.places.isEmpty())
        assertTrue(back.placeVisits.isEmpty())
    }

    @Test
    fun versionTenBackupsStillLoad() {
        val v10 = """{"app":"life-tracker","version":10,"exportedAt":"x","entries":[],"places":[],"placeVisits":[]}"""
        val back = BackupCodec.decode(v10)
        assertEquals(10, back.version)
        assertTrue(back.trips.isEmpty())
        assertTrue(back.tripPoints.isEmpty())
    }

    @Test
    fun visitsWithoutAConfidenceStillLoadAndOnesWithItKeepIt() {
        val v13 = """{"app":"life-tracker","version":13,"exportedAt":"x","entries":[],"placeVisits":[["v1","p1",1,2,28.6,77.2,"stop",0,0]]}"""
        val old = BackupCodec.decode(v13).placeVisits.single()
        assertEquals(-1, old.confidence)
        val back = BackupCodec.decode(BackupCodec.encode(full)).placeVisits
        assertEquals(82, back[0].confidence)
        assertEquals(-1, back[1].confidence)
    }

    @Test
    fun versionElevenBackupsStillLoad() {
        val v11 = """{"app":"life-tracker","version":11,"exportedAt":"x","entries":[],"trips":[],"tripPoints":[]}"""
        val back = BackupCodec.decode(v11)
        assertEquals(11, back.version)
        assertTrue(back.rawFixes.isEmpty())
    }

    @Test
    fun readingsAloneMakeABackupNonEmptyAndComeBackExactly() {
        val only = BackupData(12, "x", emptyList(), rawFixes = full.rawFixes)
        assertTrue(!only.isEmpty)
        assertEquals(full.rawFixes, BackupCodec.decode(BackupCodec.encode(only)).rawFixes)
    }

    @Test
    fun versionTwelveReadingsWithoutASpeedStillLoad() {
        val v12 = """{"app":"life-tracker","version":12,"exportedAt":"x","entries":[],"rawFixes":[{"day":20000,"rows":"1000,28000000,77000000,12;60000,10,-5,8"}]}"""
        val back = BackupCodec.decode(v12)
        assertEquals(2, back.rawFixes.size)
        assertEquals(20000L * 86_400_000L + 1000L, back.rawFixes[0].ms)
        assertEquals(28.0, back.rawFixes[0].lat, 0.0)
        assertEquals(-1f, back.rawFixes[0].speed, 0f)
        assertEquals(-1f, back.rawFixes[1].speed, 0f)
    }

    @Test
    fun theSpeedOfAReadingComesBackAndNoSpeedStaysNoSpeed() {
        val list = listOf(
            RawFixEntity(1_760_000_000_000L, 28.61, 77.21, 10f, 13.4f),
            RawFixEntity(1_760_000_060_000L, 28.62, 77.22, 10f),
        )
        val back = BackupCodec.decode(BackupCodec.encode(BackupData(13, "x", emptyList(), rawFixes = list))).rawFixes
        assertEquals(13.4f, back[0].speed, 0.001f)
        assertEquals(-1f, back[1].speed, 0f)
    }

    @Test
    fun theNewValuesOfAReadingComeBack() {
        val back = BackupCodec.decode(BackupCodec.encode(full)).rawFixes.sortedBy { it.ms }
        val rich = back.single { it.ms == 1_760_200_005_000L }
        assertEquals(92f, rich.bearing, 0f)
        assertEquals(211.5, rich.altitude!!, 0.0)
        assertEquals(64, rich.battery)
        assertEquals(98_765L, rich.steps)
        assertEquals(FixSource.GPS, rich.source)
        assertEquals("pr1", rich.profileId)
        val plain = back.single { it.ms == 1_760_000_090_500L }
        assertEquals(-1f, plain.bearing, 0f)
        assertEquals(null, plain.altitude)
        assertEquals("", plain.source)
        assertEquals(-1L, plain.steps)
    }

    @Test
    fun aReadingWithNothingNewKeepsTheShortRow() {
        val text = BackupCodec.encode(BackupData(27, "x", emptyList(), rawFixes = listOf(RawFixEntity(1_760_000_000_000L, 28.61, 77.21, 10f, 2f))))
        assertEquals(false, text.contains("OLD") || text.contains("gps"))
        assertEquals(5, Regex("\"rows\": \"([^\"]*)\"").find(text)!!.groupValues[1].split(',').size)
    }

    @Test
    fun commasInASourceDoNotBreakTheRow() {
        val odd = RawFixEntity(1_760_000_000_000L, 28.61, 77.21, 10f, source = "a,b;c", profileId = "x,y")
        val back = BackupCodec.decode(BackupCodec.encode(BackupData(27, "x", emptyList(), rawFixes = listOf(odd)))).rawFixes.single()
        assertEquals("a_b_c", back.source)
        assertEquals("x_y", back.profileId)
    }

    @Test
    fun pauseSettingsOfAPlaceSurviveAndAnOldFileMeansOff() {
        val back = BackupCodec.decode(BackupCodec.encode(full)).places.single { it.id == "p2" }
        assertEquals(true, back.pauseHere)
        assertEquals("Home Wi-Fi\nGym, guest", back.pauseWifi)
        assertEquals(true, back.pauseMotionless)
        assertEquals(30, back.heartbeatMin)
        assertEquals(45, back.entryDelaySec)
        val old = """{"app":"life-tracker","version":26,"exportedAt":"x","entries":[],"places":[{"id":"p","name":"A","kind":"home","lat":1.0,"lng":2.0,"radiusM":50,"archived":false,"createdMs":5}]}"""
        val place = BackupCodec.decode(old).places.single()
        assertEquals(false, place.pauseHere)
        assertEquals("", place.pauseWifi)
        assertEquals(0, place.heartbeatMin)
        assertEquals(-1, place.entryDelaySec)
    }

    @Test
    fun editsNotesAndProfilesKeepTheirUndoneAndHiddenTimes() {
        val back = BackupCodec.decode(BackupCodec.encode(full))
        assertEquals(0L, back.tripEdits.single { it.id == "e1" }.undoneMs)
        assertEquals(1_760_300_500_000L, back.tripEdits.single { it.id == "e2" }.undoneMs)
        assertEquals("", back.pointNotes.single { it.ms == 1_760_200_010_000L }.note)
        assertEquals(1_760_300_000_000L, back.trackingProfiles.single { it.id == "pr2" }.deletedAt)
        assertEquals(false, back.trackingProfiles.single { it.id == "pr2" }.enabled)
    }

    @Test
    fun yourOwnMapStylesKeepTheirKeyAndHiddenFlag() {
        val styles = listOf(
            MapStyleEntity("my-1", "Satellite \"mine\"", "https://t.example.com/{z}/{x}/{y}.jpg?k={key}", "abc", true, 1_760_400_000_000L),
            MapStyleEntity("my-2", "Other", "https://m.example.com/style.json", "", false, 1_760_400_100_000L),
        )
        val back = BackupCodec.decode(BackupCodec.encode(full.copy(mapStyles = styles)))
        assertEquals(styles, back.mapStyles)
        assertEquals(false, BackupData(28, "x", emptyList(), mapStyles = styles).isEmpty)
    }

    @Test
    fun aBackupOfOnlyEditsOrProfilesIsNotEmpty() {
        assertEquals(false, BackupData(27, "x", emptyList(), tripEdits = full.tripEdits).isEmpty)
        assertEquals(false, BackupData(27, "x", emptyList(), pointNotes = full.pointNotes).isEmpty)
        assertEquals(false, BackupData(27, "x", emptyList(), trackingProfiles = full.trackingProfiles).isEmpty)
    }

    @Test
    fun damagedReadingsAreRefusedNotCrashed() {
        val bad = """{"app":"life-tracker","version":12,"exportedAt":"x","entries":[],"rawFixes":[{"day":20000,"rows":"1,2,x,4"}]}"""
        expectRefusal(bad)
    }

    @Test
    fun tripsAloneMakeABackupNonEmpty() {
        val only = BackupData(11, "x", emptyList(), trips = full.trips)
        assertTrue(!only.isEmpty)
        assertEquals(full.trips, BackupCodec.decode(BackupCodec.encode(only)).trips)
    }

    @Test
    fun garbageIsRefused() {
        expectRefusal("hello")
        expectRefusal("{}")
        expectRefusal("""{"app":"streak","version":1,"entries":[]}""")
        expectRefusal("""{"app":"life-tracker","version":99,"entries":[]}""")
        expectRefusal("""{"app":"life-tracker","version":1,"entries":[{"id":1}]}""")
    }

    private fun expectRefusal(text: String) {
        try {
            BackupCodec.decode(text)
            fail("Should have refused: $text")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun rulesComeBackExactlyAndAreKeptInTheBackup() {
        val rules = listOf(
            RuleEntity(
                "r1", "Gym \"done\"", true, """{"kind":"arrive","params":{"placeId":"p1"}}""", """[{"kind":"days","params":{"days":"1,2,3"}}]""",
                """[{"kind":"tick_habit","params":{"habitId":"h1"}}]""", 60, 1_760_000_000_000L, 1_760_100_000_000L, 4, 2,
            ),
            RuleEntity("r2", "Night", false, """{"kind":"time","params":{"at":"1380"}}""", "[]", "[]", 0, 1_760_000_000_001L, 0L, 0, 3),
        )
        val back = BackupCodec.decode(BackupCodec.encode(full.copy(rules = rules)))
        assertEquals(rules, back.rules)
        assertEquals(false, BackupData(29, "x", emptyList(), rules = rules).isEmpty)
        // A file from before version 29 has no rules and still reads.
        assertTrue(BackupCodec.decode(BackupCodec.encode(full.copy(rules = emptyList()))).rules.isEmpty())
    }

    @Test
    fun goalsComeBackExactlyAndAreKeptInTheBackup() {
        val goals = listOf(
            GoalEntity("g1", "Out \"more\"", GoalMeasures.HOURS_OUT, "", "home", "", GoalPeriods.WEEK, 7, GoalDirections.AT_LEAST, 10.0, true, 1_760_000_000_000L, 0),
            GoalEntity("g2", "Less travel", GoalMeasures.HOURS_TRAVEL, "", "", "car", GoalPeriods.DAYS, 30, GoalDirections.AT_MOST, 2.5, false, 1_760_000_000_001L, 1),
        )
        val back = BackupCodec.decode(BackupCodec.encode(full.copy(goals = goals)))
        assertEquals(goals, back.goals)
        assertEquals(false, BackupData(30, "x", emptyList(), goals = goals).isEmpty)
        // A file from before version 30 has no goals and still reads.
        assertTrue(BackupCodec.decode(BackupCodec.encode(full.copy(goals = emptyList()))).goals.isEmpty())
    }
}

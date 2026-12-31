package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.combustiblelemonlabs.bioshot.core.database.BackupCoordinator
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.database.DatabaseMigrationException
import com.combustiblelemonlabs.bioshot.core.database.DefaultDrugRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultInjectionLogRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultMedicationRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultSymptomRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultWeightRepository
import com.combustiblelemonlabs.bioshot.core.database.DrugEntity
import com.combustiblelemonlabs.bioshot.core.database.DrugRepository
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogEntity
import com.combustiblelemonlabs.bioshot.core.database.InjectionLogRepository
import com.combustiblelemonlabs.bioshot.core.database.MedicationEntity
import com.combustiblelemonlabs.bioshot.core.database.MedicationRepository
import com.combustiblelemonlabs.bioshot.core.database.SettingsRepository
import com.combustiblelemonlabs.bioshot.core.database.SymptomEntryEntity
import com.combustiblelemonlabs.bioshot.core.database.SymptomRepository
import com.combustiblelemonlabs.bioshot.core.database.WeightLogEntity
import com.combustiblelemonlabs.bioshot.core.database.WeightRepository
import com.combustiblelemonlabs.bioshot.core.model.AdministrationKind
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.WorkManagerReminderScheduler
import com.combustiblelemonlabs.bioshot.core.pk.DrugSeeder
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduler
import com.combustiblelemonlabs.bioshot.core.usecase.RescheduleRemindersUseCase
import com.combustiblelemonlabs.bioshot.feature.log.InjectionLogDraft
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class BioShotViewModel(
    application: Application,
    injectedScheduler: ReminderScheduler? = null,
    /** Database file name. Production uses the default; tests pass a unique name per test. */
    private val dbName: String = BackupCoordinator.DB_NAME,
) : AndroidViewModel(application) {

    /** Secondary constructor for Java reflection (AndroidViewModelFactory) and tests. */
    constructor(application: Application) : this(application, null, BackupCoordinator.DB_NAME)

    private data class Repositories(
        val medication: MedicationRepository,
        val injectionLog: InjectionLogRepository,
        val symptom: SymptomRepository,
        val weight: WeightRepository,
        val drug: DrugRepository
    )

    private val appContext = application

    private val _migrationError = MutableStateFlow<String?>(null)

    /** Set when a migration failed; the database file is deliberately kept for manual recovery. */
    val migrationError: StateFlow<String?> = _migrationError.asStateFlow()

    private var database: BioShotDatabase? = null
    private val repositories = MutableStateFlow<Repositories?>(null)

    val settingsRepository = SettingsRepository(appContext)

    private val rescheduleReminders = RescheduleRemindersUseCase(
        injectedScheduler ?: WorkManagerReminderScheduler(appContext)
    )

    private val _reminderStateVersion = MutableStateFlow(0L)

    init {
        initDatabaseAndRepositories()
        viewModelScope.launch {
            _reminderStateVersion.collect { version ->
                // Version zero is the initial emission; only real mutations reschedule.
                if (version == 0L) return@collect
                rescheduleAllReminders()
            }
        }
    }

    /** The single funnel every data mutation calls after it commits. */
    fun invalidateReminders() {
        _reminderStateVersion.value++
    }

    private suspend fun rescheduleAllReminders() {
        val repos = repositories.value ?: return
        val meds = repos.medication.getAllMedications().first()
        val logs = repos.injectionLog.getAllInjectionLogs().first()
        rescheduleReminders(
            medications = meds,
            injectionLogs = logs,
            remindersEnabled = settingsRepository.remindersEnabled.first(),
            reminders = settingsRepository.customReminders.first(),
            preferredHour = settingsRepository.reminderHour.first(),
            preferredMinute = settingsRepository.reminderMinute.first(),
        )
    }

    private fun initDatabaseAndRepositories() {
        val db = try {
            BioShotDatabase.getDatabase(appContext, dbName)
        } catch (e: DatabaseMigrationException) {
            // Surface the error and keep the DB file. Auto-recreation destroyed user data.
            _migrationError.value = e.message
            return
        }
        database = db
        repositories.value = Repositories(
            medication = DefaultMedicationRepository(db.medicationDao()),
            injectionLog = DefaultInjectionLogRepository(db.injectionLogDao()),
            symptom = DefaultSymptomRepository(db.symptomDao()),
            weight = DefaultWeightRepository(db.weightDao()),
            drug = DefaultDrugRepository(db.drugDao())
        )
    }

    /**
     * Seeds the clinical drug catalog (idempotent). Called from MainActivity.onCreate so the
     * catalog is populated once per app launch, outside the ViewModel's test path.
     */
    fun seedDrugCatalog() {
        viewModelScope.launch {
            val db = database ?: return@launch
            // Seeding failure must never crash the app: an empty catalog is safe (unlinked
            // medications fall back to the policy default half-life). DrugSeeder releases its
            // once-per-process guard on failure, so the next launch retries.
            runCatching { DrugSeeder.seedIfEmpty(db) }
                .onFailure { Log.e("BioShot", "Drug catalog seeding failed", it) }
        }
    }

    /** Drops all data and recreates the database from scratch. Only call after user confirmation. */
    fun resetDatabase() {
        repositories.value = null
        val previous = database
        database = null
        _migrationError.value = null
        // The reset deletes every row; a selection pointing at a now-gone medication id
        // must not survive (same stale-selection shape as deleteMedication).
        _selectedMedicationId.value = 0L
        if (dbName == BackupCoordinator.DB_NAME) {
            BioShotDatabase.recreateDatabase(appContext)
        } else {
            previous?.close()
            BioShotDatabase.recreateTestDatabase(appContext, dbName)
        }
        initDatabaseAndRepositories()
        // The recreated database has an empty catalog; let the seeder run again next launch.
        DrugSeeder.reset()
        invalidateReminders()
    }

    /** Verifies database integrity. */
    fun checkDatabaseErrors() {
        viewModelScope.launch {
            if (_migrationError.value != null) return@launch
            try {
                database?.openHelper?.readableDatabase?.query("SELECT 1")?.use { cursor ->
                    cursor.moveToFirst()
                }
            } catch (e: DatabaseMigrationException) {
                _migrationError.value = e.message
            } catch (e: Exception) {
                _migrationError.value = e.message ?: "Database check failed with an unknown error"
            }
        }
    }

    val forceDark: StateFlow<Boolean> = settingsRepository.forceDark
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val remindersEnabled: StateFlow<Boolean> = settingsRepository.remindersEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val customReminders: StateFlow<List<CustomReminder>> = settingsRepository.customReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CustomReminder.DEFAULT_REMINDERS)
    val reminderHour: StateFlow<Int> = settingsRepository.reminderHour
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -1)
    val reminderMinute: StateFlow<Int> = settingsRepository.reminderMinute
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -1)

    fun setForceDark(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setForceDark(enabled) }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRemindersEnabled(enabled)
            invalidateReminders()
        }
    }

    fun setCustomReminders(reminders: List<CustomReminder>) {
        viewModelScope.launch {
            settingsRepository.setCustomReminders(reminders)
            invalidateReminders()
        }
    }

    fun setReminderTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            settingsRepository.setReminderTime(hour, minute)
            invalidateReminders()
        }
    }

    val medications: StateFlow<List<MedicationEntity>> = repositories
        .flatMapLatest { it?.medication?.getAllMedications() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedMedicationId = MutableStateFlow(0L)
    val selectedMedicationId: StateFlow<Long> = _selectedMedicationId.asStateFlow()

    fun setSelectedMedicationId(id: Long) {
        _selectedMedicationId.value = id
    }

    // Auto-select first ACTIVE medication when list loads and nothing is selected yet
    init {
        viewModelScope.launch {
            // Wait (bounded) for a list with at least one active medication, then select it.
            // The bound matters: with only inactive medications `first {}` would never
            // complete, keeping the Room-backed flow subscribed for the ViewModel's whole
            // lifetime. On timeout the collector is released; the user picks from the
            // dropdown instead, and a later activation re-arms nothing (selection stays 0).
            val meds = withTimeoutOrNull(AUTO_SELECT_TIMEOUT_MS) {
                medications.first { list -> list.any { it.isActive } }
            }
            if (meds != null && _selectedMedicationId.value == 0L) {
                val firstActive = meds.first { it.isActive }
                _selectedMedicationId.value = firstActive.id
            }
        }
    }

    val injectionLogs: StateFlow<List<InjectionLogEntity>> = repositories
        .flatMapLatest { it?.injectionLog?.getAllInjectionLogs() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredInjectionLogs: StateFlow<List<InjectionLogEntity>> = injectionLogs.combine(selectedMedicationId) { logs, selectedId ->
        if (selectedId == 0L) logs else logs.filter { it.medicationId == selectedId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shotCount: StateFlow<Int> = filteredInjectionLogs.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val symptomEntries: StateFlow<List<SymptomEntryEntity>> = repositories
        .flatMapLatest { it?.symptom?.getAllSymptomEntries() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weightLogs: StateFlow<List<WeightLogEntity>> = repositories
        .flatMapLatest { it?.weight?.getAllWeightLogs() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val drugs: StateFlow<List<DrugEntity>> = repositories
        .flatMapLatest { it?.drug?.getAllDrugs() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Direct read of the committed medication rows (bypasses the Flow), so tests can assert on
     *  database state without depending on Flow re-emission timing. */
    suspend fun getMedicationsNow(): List<MedicationEntity> =
        repositories.value?.medication?.getAllMedicationsList() ?: emptyList()

    fun insertMedication(
        name: String,
        dosage: String,
        frequency: ScheduleType,
        customIntervalDays: Int,
        deviceType: DeviceType,
        notes: String?,
        isInitialLoadingDose: Boolean = false,
        inventoryCount: Int = 0,
        expirationDate: Long? = null,
        medicationType: String = "biologic",
        isActive: Boolean = true,
        drugId: Long? = null,
    ) {
        viewModelScope.launch {
            repositories.value?.medication?.insertMedication(
                MedicationEntity(
                    name = name,
                    dosage = dosage,
                    frequency = frequency,
                    customIntervalDays = customIntervalDays,
                    deviceType = deviceType,
                    notes = notes,
                    isInitialLoadingDose = isInitialLoadingDose,
                    loadingDoseAmount = dosage.takeIf { isInitialLoadingDose },
                    inventoryCount = inventoryCount,
                    expirationDate = expirationDate,
                    medicationType = medicationType,
                    isActive = isActive,
                    drugId = drugId,
                )
            )
            invalidateReminders()
        }
    }

    fun deactivateMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            repositories.value?.medication?.updateMedication(medication.copy(isActive = false))
            invalidateReminders()
        }
    }

    fun activateMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            val repos = repositories.value ?: return@launch
            // Deactivating the other active medications of the same type and activating
            // this one commit in a single SQLite transaction, so a crash mid-sequence
            // can never leave zero active medications of the type.
            repos.medication.activateMedicationExclusively(medication)
            invalidateReminders()
        }
    }

    /**
     * Replaces [deactivated] with [replacement] atomically: the deactivation and the
     * insert (when [insertReplacement] is true) or in-place update commit together in
     * a single SQLite transaction. Backs the conflict dialog's Replace action, so a
     * crash between the two writes can never leave the medication type without its
     * active medication.
     */
    fun replaceActiveMedication(
        deactivated: MedicationEntity,
        replacement: MedicationEntity,
        insertReplacement: Boolean,
    ) {
        viewModelScope.launch {
            val repos = repositories.value ?: return@launch
            repos.medication.replaceActiveMedication(deactivated, replacement, insertReplacement)
            invalidateReminders()
        }
    }

    fun updateMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            repositories.value?.medication?.updateMedication(medication)
            invalidateReminders()
        }
    }

    fun deleteMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            repositories.value?.medication?.deleteMedication(medication)
            // Defense-in-depth: the form's guard already requires an existing ACTIVE
            // medication, but a selection pointing at a deleted med must not survive the
            // delete regardless — no FK enforces injection_logs.medicationId.
            if (_selectedMedicationId.value == medication.id) {
                _selectedMedicationId.value = 0L
            }
            invalidateReminders()
        }
    }

    fun insertInjectionLog(medicationId: Long, site: InjectionSite, dosageGiven: String, lotNumber: String?, notes: String?, painLevel: Int?, sideEffects: List<String>, timestamp: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            val entry = InjectionLogEntity(
                medicationId = medicationId,
                timestamp = timestamp,
                site = site,
                dosageGiven = dosageGiven,
                lotNumber = lotNumber,
                notes = notes,
                painLevel = painLevel?.coerceIn(0, 10),
                sideEffects = sideEffects
            )
            repositories.value?.injectionLog?.insertInjectionLog(entry)
            invalidateReminders()
        }
    }

    /**
     * Route-aware insert used by the injection-log form: accepts the full
     * [InjectionLogDraft] including the IV-infusion columns. SC drafts leave the
     * infusion fields null. The legacy parameter-list overload above is kept
     * intact for existing callers and tests.
     */
    fun insertInjectionLog(draft: InjectionLogDraft) {
        viewModelScope.launch {
            val isIv = draft.kind == AdministrationKind.IV_INFUSION
            val entry = InjectionLogEntity(
                medicationId = draft.medicationId,
                timestamp = draft.timestamp,
                site = draft.site,
                dosageGiven = draft.dosageGiven,
                lotNumber = draft.lotNumber,
                notes = draft.notes,
                painLevel = draft.painLevel?.coerceIn(0, 10),
                sideEffects = draft.sideEffects,
                kind = draft.kind,
                infusionStartedAt = if (isIv) draft.infusionStartedAt else null,
                infusionEndedAt = if (isIv) draft.infusionEndedAt else null,
                premedication = if (isIv) draft.premedication?.takeIf { it.isNotBlank() } else null,
                reactionSeverity = if (isIv) draft.reactionSeverity?.coerceIn(0, 4) else null,
                facility = if (isIv) draft.facility?.takeIf { it.isNotBlank() } else null,
            )
            repositories.value?.injectionLog?.insertInjectionLog(entry)
            invalidateReminders()
        }
    }

    fun deleteInjectionLog(log: InjectionLogEntity) {
        viewModelScope.launch {
            repositories.value?.injectionLog?.deleteInjectionLog(log)
            invalidateReminders()
        }
    }

    fun updateInjectionLog(log: InjectionLogEntity) {
        viewModelScope.launch {
            repositories.value?.injectionLog?.updateInjectionLog(log)
            invalidateReminders()
        }
    }

    fun insertSymptomEntry(severity: Int, symptomName: String, notes: String?, tags: List<String>) {
        viewModelScope.launch {
            repositories.value?.symptom?.insertSymptomEntry(
                SymptomEntryEntity(
                    severity = severity.coerceIn(1, 10),
                    symptomName = symptomName,
                    notes = notes,
                    tags = tags
                )
            )
            invalidateReminders()
        }
    }

    fun deleteSymptomEntry(entry: SymptomEntryEntity) {
        viewModelScope.launch {
            repositories.value?.symptom?.deleteSymptomEntry(entry)
            invalidateReminders()
        }
    }

    fun insertWeightLog(weight: Double, unit: String, bodyFatPercentage: Double?, waistCm: Double?, notes: String?, timestamp: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            repositories.value?.weight?.insertWeightLog(
                WeightLogEntity(
                    timestamp = timestamp,
                    weight = weight,
                    unit = unit,
                    bodyFatPercentage = bodyFatPercentage,
                    waistCm = waistCm,
                    notes = notes
                )
            )
            invalidateReminders()
        }
    }

    fun deleteWeightLog(log: WeightLogEntity) {
        viewModelScope.launch {
            repositories.value?.weight?.deleteWeightLog(log)
            invalidateReminders()
        }
    }

    /**
     * Debug-only demo seeder (Settings → debug section). Appends one clearly-labeled demo
     * biologic medication, six injection logs whose intervals shorten from 56 toward 50 days
     * (lands the interval-drift card in RUNNING_SHORT), and weight logs linked to the three
     * most recent injections — so the dashboard cards render meaningful data immediately.
     *
     * Strictly additive: existing rows are never wiped or modified. Enforces the
     * one-active-per-type invariant (the same one the wizard and [activateMedicationExclusively]
     * enforce) by retiring any existing active biologic before the demo med goes active, and
     * is idempotent: a second tap adds nothing.
     *
     * Goes through the repositories/DAOs (no raw SQL) so enum/FK storage and generated row ids
     * are handled by Room; the insert methods return the generated row Longs used to link
     * child rows.
     *
     * @return null on success, or a human-readable message for the caller to surface.
     */
    suspend fun loadDemoData(): String? {
        val db = database
        val repos = repositories.value
        if (db == null || repos == null) return "Database is not available"
        return try {
            // The dedupe check runs INSIDE the seeding transaction: Room serializes
            // withTransaction calls on its single connection, so two concurrent taps
            // cannot both pass the check-then-act gap and stack demo rows. The
            // transaction also collapses the writes into one DB operation so Room's IO
            // threads can't race the file open under Robolectric (the SQLITE_CANTOPEN
            // code-14 burst that starved this test).
            var alreadySeeded = false
            db.withTransaction {
                alreadySeeded = repos.medication.getAllMedicationsList()
                    .any { it.name == DEMO_MEDICATION_NAME }
                if (!alreadySeeded) {
                    seedDemoRows(repos)
                }
            }
            if (alreadySeeded) {
                "Demo data is already loaded — nothing was added."
            } else {
                invalidateReminders()
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            e.message ?: e.toString()
        }
    }

    /** Seeding body; must run inside [loadDemoData]'s transaction for atomicity. */
    private suspend fun seedDemoRows(repos: Repositories) {
        val now = System.currentTimeMillis()
        val dayMs = TimeUnit.DAYS.toMillis(1)

        val demoMedication = MedicationEntity(
            name = DEMO_MEDICATION_NAME,
            dosage = "40mg",
            frequency = ScheduleType.CUSTOM,
            customIntervalDays = 56,
            deviceType = DeviceType.PEN,
            notes = "Demo medication seeded for dashboard preview.",
            medicationType = "biologic",
            isActive = true,
        )
        val medicationId = repos.medication.insertMedication(demoMedication)
        // One active med per type: deactivates any other active biologic and activates
        // this one in a single @Transaction, from targeted UPDATE statements.
        repos.medication.activateMedicationExclusively(demoMedication.copy(id = medicationId))

        // Six logs, oldest → newest. Consecutive gaps (days): 56, 56, 54, 52, 50 —
        // a mild shortening trend (average 53.6 vs prescribed 56 → RUNNING_SHORT).
        // The newest log sits ~12 days ago so the hero countdown and
        // interval-progress have a live, partially-elapsed interval to render.
        val daysAgo = longArrayOf(280, 224, 168, 114, 62, 12)
        val sites = listOf(
            InjectionSite.ABDOMEN_LEFT,
            InjectionSite.ABDOMEN_RIGHT,
            InjectionSite.THIGH_LEFT,
            InjectionSite.THIGH_RIGHT,
            InjectionSite.ARM_LEFT,
            InjectionSite.BUTTOCK_LEFT,
        )
        val injectionIds = daysAgo.mapIndexed { index, days ->
            repos.injectionLog.insertInjectionLog(
                InjectionLogEntity(
                    medicationId = medicationId,
                    timestamp = now - days * dayMs,
                    site = sites[index],
                    dosageGiven = "40mg",
                    notes = "Demo injection log.",
                    painLevel = 2,
                    sideEffects = emptyList(),
                )
            )
        }

        // Weight logs linked to the three most recent injections (FK injectionLogId),
        // each timestamped the day after its injection, so the weight tracker and
        // weight-by-dose-step views have data tied to real dose events.
        val demoWeights = listOf(183.2 to 21.4, 182.6 to 21.1, 181.9 to 20.8)
        injectionIds.takeLast(demoWeights.size).forEachIndexed { offset, logId ->
            val (weight, bodyFat) = demoWeights[offset]
            val logTimestamp = repos.injectionLog.getInjectionLogById(logId)?.timestamp ?: now
            repos.weight.insertWeightLog(
                WeightLogEntity(
                    timestamp = logTimestamp + dayMs,
                    weight = weight,
                    unit = "lbs",
                    bodyFatPercentage = bodyFat,
                    notes = "Demo weight log.",
                    injectionLogId = logId,
                )
            )
        }
    }

    private companion object {
        /** Upper bound on the init auto-select wait; see the init block for why it is bounded. */
        const val AUTO_SELECT_TIMEOUT_MS = 30_000L

        /** Name of the demo medication seeded by [loadDemoData]; also its idempotency key. */
        const val DEMO_MEDICATION_NAME = "Humira (demo)"
    }
}
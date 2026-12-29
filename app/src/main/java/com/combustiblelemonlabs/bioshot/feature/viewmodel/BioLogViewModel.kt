package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.combustiblelemonlabs.bioshot.core.database.BackupCoordinator
import com.combustiblelemonlabs.bioshot.core.database.BioShotDatabase
import com.combustiblelemonlabs.bioshot.core.database.DatabaseMigrationException
import com.combustiblelemonlabs.bioshot.core.database.DefaultInjectionLogRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultMedicationRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultSymptomRepository
import com.combustiblelemonlabs.bioshot.core.database.DefaultWeightRepository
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
import com.combustiblelemonlabs.bioshot.core.usecase.ReminderScheduler
import com.combustiblelemonlabs.bioshot.core.usecase.RescheduleRemindersUseCase
import com.combustiblelemonlabs.bioshot.feature.log.InjectionLogDraft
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
        val weight: WeightRepository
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
            weight = DefaultWeightRepository(db.weightDao())
        )
    }

    /** Drops all data and recreates the database from scratch. Only call after user confirmation. */
    fun resetDatabase() {
        repositories.value = null
        val previous = database
        database = null
        _migrationError.value = null
        if (dbName == BackupCoordinator.DB_NAME) {
            BioShotDatabase.recreateDatabase(appContext)
        } else {
            previous?.close()
            BioShotDatabase.recreateTestDatabase(appContext, dbName)
        }
        initDatabaseAndRepositories()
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
            // Wait for a list with at least one active medication, then select it.
            // Using first {} instead of collect {} stops the collector after selection,
            // allowing the medications flow to go cold when no UI is observing it.
            val meds = medications.first { list -> list.any { it.isActive } }
            if (_selectedMedicationId.value == 0L) {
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
}

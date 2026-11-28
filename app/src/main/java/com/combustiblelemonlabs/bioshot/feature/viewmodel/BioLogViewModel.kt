package com.combustiblelemonlabs.bioshot.feature.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.combustiblelemonlabs.bioshot.core.model.DeviceType
import com.combustiblelemonlabs.bioshot.core.model.InjectionSite
import com.combustiblelemonlabs.bioshot.core.model.ScheduleType
import com.combustiblelemonlabs.bioshot.core.notifications.CustomReminder
import com.combustiblelemonlabs.bioshot.core.notifications.WorkManagerReminderScheduler
import com.combustiblelemonlabs.bioshot.core.usecase.RescheduleRemindersUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class BioShotViewModel(application: Application) : AndroidViewModel(application) {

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
        WorkManagerReminderScheduler(appContext)
    )

    init {
        initDatabaseAndRepositories()
    }

    private fun initDatabaseAndRepositories() {
        val db = try {
            BioShotDatabase.getDatabase(appContext)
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
        database = null
        _migrationError.value = null
        BioShotDatabase.recreateDatabase(appContext)
        initDatabaseAndRepositories()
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
        viewModelScope.launch { settingsRepository.setRemindersEnabled(enabled) }
    }

    fun setCustomReminders(reminders: List<CustomReminder>) {
        viewModelScope.launch { settingsRepository.setCustomReminders(reminders) }
    }

    fun setReminderTime(hour: Int, minute: Int) {
        viewModelScope.launch { settingsRepository.setReminderTime(hour, minute) }
    }

    val medications: StateFlow<List<MedicationEntity>> = repositories
        .flatMapLatest { it?.medication?.getAllMedications() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val injectionLogs: StateFlow<List<InjectionLogEntity>> = repositories
        .flatMapLatest { it?.injectionLog?.getAllInjectionLogs() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val symptomEntries: StateFlow<List<SymptomEntryEntity>> = repositories
        .flatMapLatest { it?.symptom?.getAllSymptomEntries() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weightLogs: StateFlow<List<WeightLogEntity>> = repositories
        .flatMapLatest { it?.weight?.getAllWeightLogs() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun insertMedication(name: String, dosage: String, frequency: ScheduleType, customIntervalDays: Int, deviceType: DeviceType, notes: String?) {
        viewModelScope.launch {
            repositories.value?.medication?.insertMedication(
                MedicationEntity(
                    name = name,
                    dosage = dosage,
                    frequency = frequency,
                    customIntervalDays = customIntervalDays,
                    deviceType = deviceType,
                    notes = notes
                )
            )
        }
    }

    fun updateMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            repositories.value?.medication?.updateMedication(medication)
        }
    }

    fun deleteMedication(medication: MedicationEntity) {
        viewModelScope.launch {
            repositories.value?.medication?.deleteMedication(medication)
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
            // A new injection changes the next dose, so refresh every medication's
            // reminders instead of leaving work scheduled for the previous dose.
            rescheduleReminders(
                medications = medications.value,
                injectionLogs = injectionLogs.value + entry,
                remindersEnabled = remindersEnabled.value,
                reminders = customReminders.value,
                preferredHour = reminderHour.value,
                preferredMinute = reminderMinute.value,
            )
        }
    }

    fun deleteInjectionLog(log: InjectionLogEntity) {
        viewModelScope.launch {
            repositories.value?.injectionLog?.deleteInjectionLog(log)
        }
    }

    fun updateInjectionLog(log: InjectionLogEntity) {
        viewModelScope.launch {
            repositories.value?.injectionLog?.updateInjectionLog(log)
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
        }
    }

    fun deleteSymptomEntry(entry: SymptomEntryEntity) {
        viewModelScope.launch {
            repositories.value?.symptom?.deleteSymptomEntry(entry)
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
        }
    }

    fun deleteWeightLog(log: WeightLogEntity) {
        viewModelScope.launch {
            repositories.value?.weight?.deleteWeightLog(log)
        }
    }
}

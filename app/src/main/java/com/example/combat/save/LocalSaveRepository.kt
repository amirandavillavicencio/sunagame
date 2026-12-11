package com.example.combat.save

import com.example.combat.model.CombatConfigBundle
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Crash-safe, offline, local file repository for Suna Detective saves.
 *
 * Crash & corruption protection strategy:
 * 1. Validates payload semantically before committing.
 * 2. Encodes into a SHA-256 verified JSON envelope and double-checks decode round-trip.
 * 3. Writes to a temporary file (`suna_save.json.tmp`) with explicit `fsync`.
 * 4. Preserves the previous verified primary save as an atomic backup (`suna_save.json.bak`).
 * 5. Atomically moves the temp file over the primary save (`ATOMIC_MOVE` with safe fallback).
 * 6. On load, if the primary file is missing/truncated/corrupted/tampered, transparently
 *    recovers from the verified `.bak` backup and restores primary integrity.
 */
class LocalSaveRepository(
    private val saveDir: File
) {
    private val primaryFile: File get() = File(saveDir, PRIMARY_FILE_NAME)
    private val backupFile: File get() = File(saveDir, BACKUP_FILE_NAME)
    private val tempFile: File get() = File(saveDir, TEMP_FILE_NAME)
    private val backupTempFile: File get() = File(saveDir, BACKUP_TEMP_FILE_NAME)

    private val ioLock = Any()

    fun save(data: SaveGameData, config: CombatConfigBundle): SaveWriteResult = synchronized(ioLock) {
        val validation = SaveStateValidator.validate(data, config)
        if (validation.isFailure) {
            return SaveWriteResult.Failure(
                validation.exceptionOrNull()?.message ?: "Estado de partida no válido para guardar"
            )
        }

        return try {
            if (!saveDir.exists() && !saveDir.mkdirs()) {
                return SaveWriteResult.Failure("No se pudo crear el directorio local de guardado")
            }

            val encoded = SaveJsonCodec.encodeEnvelope(data)
            // Verify round-trip before touching persistent files
            val selfCheck = SaveJsonCodec.decodeEnvelope(encoded)
            if (selfCheck.isFailure) {
                return SaveWriteResult.Failure("Falló la verificación previa del archivo de guardado")
            }

            // 1. Write new payload safely to temporary file + fsync
            writeAtomicallyToTemp(tempFile, encoded)

            // 2. If a valid primary save already exists, safely preserve it in .bak before replacing
            if (primaryFile.exists()) {
                val existingPrimaryRaw = runCatching { primaryFile.readText(Charsets.UTF_8) }.getOrNull()
                if (existingPrimaryRaw != null && decodeAndValidate(existingPrimaryRaw, config).isSuccess) {
                    writeAtomicallyToTemp(backupTempFile, existingPrimaryRaw)
                    replaceAtomically(backupTempFile, backupFile)
                }
            }

            // 3. Atomically commit temp file as the new primary save
            replaceAtomically(tempFile, primaryFile)

            SaveWriteResult.Success(data.toSummary(recoveredFromBackup = false))
        } catch (ex: Exception) {
            cleanupQuietly(tempFile)
            cleanupQuietly(backupTempFile)
            SaveWriteResult.Failure(ex.message ?: "Error al escribir el guardado local")
        }
    }

    fun load(config: CombatConfigBundle): SaveLoadResult = synchronized(ioLock) {
        val primaryExists = primaryFile.exists()
        val backupExists = backupFile.exists()
        if (!primaryExists && !backupExists) {
            return SaveLoadResult.NoSaveFound
        }

        var primaryFailureReason: String? = null
        if (primaryExists) {
            val primaryAttempt = readAndValidate(primaryFile, config)
            if (primaryAttempt.isSuccess) {
                val data = primaryAttempt.getOrThrow()
                return SaveLoadResult.Loaded(data, data.toSummary(recoveredFromBackup = false))
            }
            primaryFailureReason = primaryAttempt.exceptionOrNull()?.message
        }

        if (backupExists) {
            val backupAttempt = readAndValidate(backupFile, config)
            if (backupAttempt.isSuccess) {
                val data = backupAttempt.getOrThrow()
                // Self-heal primary from verified backup so subsequent reads stay healthy
                runCatching {
                    val backupRaw = backupFile.readText(Charsets.UTF_8)
                    writeAtomicallyToTemp(tempFile, backupRaw)
                    replaceAtomically(tempFile, primaryFile)
                }.onFailure {
                    cleanupQuietly(tempFile)
                }
                return SaveLoadResult.RecoveredFromBackup(data, data.toSummary(recoveredFromBackup = true))
            }
            val backupReason = backupAttempt.exceptionOrNull()?.message
            return SaveLoadResult.Corrupted(
                primaryFailureReason ?: backupReason ?: "Archivo de guardado y respaldo dañados"
            )
        }

        return SaveLoadResult.Corrupted(primaryFailureReason ?: "Archivo de guardado dañado")
    }

    fun hasAnySaveFile(): Boolean = synchronized(ioLock) {
        primaryFile.exists() || backupFile.exists()
    }

    fun deleteSave(): Boolean = synchronized(ioLock) {
        val a = !primaryFile.exists() || primaryFile.delete()
        val b = !backupFile.exists() || backupFile.delete()
        cleanupQuietly(tempFile)
        cleanupQuietly(backupTempFile)
        a && b
    }

    internal fun primarySaveFile(): File = primaryFile
    internal fun backupSaveFile(): File = backupFile

    private fun readAndValidate(file: File, config: CombatConfigBundle): Result<SaveGameData> = runCatching {
        val raw = file.readText(Charsets.UTF_8)
        decodeAndValidate(raw, config).getOrThrow()
    }

    private fun decodeAndValidate(raw: String, config: CombatConfigBundle): Result<SaveGameData> = runCatching {
        val data = SaveJsonCodec.decodeEnvelope(raw).getOrThrow()
        SaveStateValidator.validate(data, config).getOrThrow()
        data
    }

    private fun writeAtomicallyToTemp(targetTemp: File, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        FileOutputStream(targetTemp, false).use { fos ->
            fos.write(bytes)
            fos.flush()
            runCatching { fos.fd.sync() }
        }
    }

    private fun replaceAtomically(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            try {
                Files.move(
                    source.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: Exception) {
                if (destination.exists()) {
                    destination.delete()
                }
                check(source.renameTo(destination)) {
                    "No se pudo reemplazar el archivo de guardado de forma segura"
                }
            }
        }
    }

    private fun cleanupQuietly(file: File) {
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    companion object {
        const val PRIMARY_FILE_NAME = "suna_save.json"
        const val BACKUP_FILE_NAME = "suna_save.json.bak"
        const val TEMP_FILE_NAME = "suna_save.json.tmp"
        const val BACKUP_TEMP_FILE_NAME = "suna_save.json.bak.tmp"
    }
}

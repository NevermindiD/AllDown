package it.uvd.app.platform

import it.uvd.app.engine.EngineFiles
import it.uvd.app.system.createPrivateDir
import java.io.File

/** Per-user data folder (database, logs), created on demand. Same function as the engine folder's parent. */
fun dataDir(): File = createPrivateDir(EngineFiles.defaultDataDir()).toFile()

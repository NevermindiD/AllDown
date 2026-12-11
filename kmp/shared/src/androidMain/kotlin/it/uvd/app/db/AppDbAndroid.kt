package it.uvd.app.db

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers

fun openAppDb(context: Context, name: String = "uvd.db"): AppDatabase =
    Room.databaseBuilder<AppDatabase>(context, context.getDatabasePath(name).absolutePath)
        .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()

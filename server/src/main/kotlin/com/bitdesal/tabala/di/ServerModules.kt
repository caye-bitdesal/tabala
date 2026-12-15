package com.bitdesal.tabala.di

import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.database.DatabaseAccess
import kotlinx.serialization.json.Json
import org.koin.dsl.module

fun serverModules(config: EnvConfig, databaseAccess: DatabaseAccess) = module {
    single { config }
    single { databaseAccess }
    single {
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = false
        }
    }
}
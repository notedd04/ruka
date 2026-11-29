package com.example

import android.app.Application
import com.example.data.local.RukaDatabase
import com.example.data.local.RukaRepository
import com.example.data.network.AiProviderRouter
import com.example.data.network.DiscordGatewayManager
import com.example.data.network.DiscordRestClient
import com.example.data.network.PollinationsImageService
import com.example.data.network.RukaAgentEngine
import com.example.data.security.SecretVaultManager

class RukaApplication : Application() {
    lateinit var database: RukaDatabase
        private set
    lateinit var secretVault: SecretVaultManager
        private set
    lateinit var repository: RukaRepository
        private set
    lateinit var aiRouter: AiProviderRouter
        private set
    lateinit var discordRest: DiscordRestClient
        private set
    lateinit var pollinations: PollinationsImageService
        private set
    lateinit var agentEngine: RukaAgentEngine
        private set
    lateinit var gatewayManager: DiscordGatewayManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = RukaDatabase.getInstance(this)
        secretVault = SecretVaultManager(this)
        repository = RukaRepository(database, secretVault)
        aiRouter = AiProviderRouter()
        discordRest = DiscordRestClient()
        pollinations = PollinationsImageService()
        agentEngine = RukaAgentEngine(repository, discordRest, aiRouter, pollinations)
        gatewayManager = DiscordGatewayManager(repository, discordRest, aiRouter, agentEngine, pollinations)

        // Keep persisted online flags intact. Android may recreate the sticky Gateway
        // service with a null start Intent; the service uses these flags to restore sessions.
    }
}

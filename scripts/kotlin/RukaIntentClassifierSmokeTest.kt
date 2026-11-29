package com.example.data.network

fun main() {
    val acknowledgements = listOf("mhm", "Mhm!!", "yep", "YRP", "nice", "lol", "thank you", "  got   it. ")
    acknowledgements.forEach { input ->
        check(RukaTurnIntentClassifier.isAcknowledgementOnly(input)) { "Expected acknowledgement: '$input'" }
    }

    val explicitCommands = listOf("yep, do it", "mhmhh do it rn", "yeah delete every channel", "ok create the category")
    explicitCommands.forEach { input ->
        check(!RukaTurnIntentClassifier.isAcknowledgementOnly(input)) { "Command incorrectly classified as acknowledgement: '$input'" }
    }

    val structuralCommands = listOf(
        "delete channels and categories",
        "delete the channels",
        "delete every channel",
        "nuke all categories",
        "wipe all channels and categories",
        "remove the remaining channels"
    )
    structuralCommands.forEach { input ->
        check(RukaTurnIntentClassifier.isStructuralCleanupRequest(input)) { "Expected structural cleanup: '$input'" }
    }

    val nonStructuralCommands = listOf(
        "delete the last 20 messages in #general",
        "delete a channel named clips",
        "create a new category",
        "send a message to general"
    )
    nonStructuralCommands.forEach { input ->
        check(!RukaTurnIntentClassifier.isStructuralCleanupRequest(input)) { "Not a bulk cleanup: '$input'" }
    }

    check(RukaTurnIntentClassifier.isKeepOneRequest("delete every channel but leave one"))
    check(!RukaTurnIntentClassifier.isKeepOneRequest("delete every channel"))
    println("Ruka intent classifier runtime assertions passed")
}

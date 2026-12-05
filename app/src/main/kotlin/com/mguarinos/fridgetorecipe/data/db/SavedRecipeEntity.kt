package com.mguarinos.fridgetorecipe.data.db

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "saved_recipes")
data class SavedRecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val usedJson: List<String>,
    val missingJson: List<String>,
    val stepsJson: List<String>,
    val minutes: Int,
    val languageTag: String,
    val modelId: String,
    val inputIngredientsJson: List<String>,
    val createdAtEpochMs: Long
)

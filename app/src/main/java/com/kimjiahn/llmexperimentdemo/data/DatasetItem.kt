package com.kimjiahn.llmexperimentdemo.data

data class DatasetItem(
    val queryId: String,
    val dataset: String,
    val question: String,
    val choices: List<String>?,
    val goldAnswer: String,
    val taskType: String
)
package com.kimjiahn.llmexperimentdemo.logging

import android.util.Log

object TrialRepository {
    private val trials = mutableListOf<TrialRecord>()

    fun addTrial(record: TrialRecord) {
        trials.add(record)
        Log.d("DEBUG_TRIAL_SAVED", "trialId=${record.trialId} queryId=${record.queryId} policy=${record.policy} count=${trials.size}")
        Log.d("DEBUG_TRIAL_COUNT", "count=${trials.size}")
    }

    fun getAllTrials(): List<TrialRecord> = trials.toList()

    fun getRecentTrials(limit: Int): List<TrialRecord> = trials.takeLast(limit)

    fun clear() {
        trials.clear()
        Log.d("DEBUG_TRIAL_LOGS_CLEARED", "All trials cleared count=0")
    }

    fun count(): Int = trials.size
}

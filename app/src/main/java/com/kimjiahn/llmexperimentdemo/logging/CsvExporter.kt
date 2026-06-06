package com.kimjiahn.llmexperimentdemo.logging

import android.content.Context
import android.util.Log
import android.os.Environment
import java.io.File

data class CsvExportResult(
    val success: Boolean,
    val filePath: String?,
    val rowCount: Int,
    val errorMessage: String?
)

object CsvExporter {

    private val HEADER = listOf(
        "experiment_id", "session_id", "trial_id", "policy", "selected_mode", "final_answer_source",
        "edge_request_id", "server_model", "input_tokens", "output_tokens", "http_status_code", "server_timing_json",
        "router_mode", "router_selected_backend", "router_question_len", "router_rule_reason",
        "query_order", "query_id", "dataset", "task_type", "prompt", "gold_answer",
        "response_text", "extracted_answer", "is_correct",
        "confidence", "confidence_threshold", "fallback_used",
        "success", "error_type",
        "start_timestamp_ms", "end_timestamp_ms", "client_latency_ms",
        "local_latency_ms", "edge_client_latency_ms", "server_latency_ms", "network_overhead_ms",
        "battery_percent_before", "battery_percent_after", "battery_percent_delta",
        "battery_voltage_before_mv", "battery_voltage_after_mv",
        "battery_current_before_ua", "battery_current_after_ua",
        "battery_charge_before_uah", "battery_charge_after_uah", "battery_charge_delta_uah",
        "battery_temperature_before_c", "battery_temperature_after_c",
        "estimated_energy_mwh",
        "network_type_before", "network_type_after",
        "rx_bytes_before", "rx_bytes_after", "rx_bytes_delta",
        "tx_bytes_before", "tx_bytes_after", "tx_bytes_delta",
        "device_model", "android_version", "app_version"
    ).joinToString(",")

    fun exportToCsv(
        context: Context,
        records: List<TrialRecord>,
        filePrefix: String = "result"
    ): CsvExportResult {
        Log.d("DEBUG_CSV_EXPORT_START", "records=${records.size}")

        if (records.isEmpty()) {
            Log.d("DEBUG_CSV_EXPORT_ERROR", "No records to export")
            return CsvExportResult(
                success = false,
                filePath = null,
                rowCount = 0,
                errorMessage = "no records"
            )
        }

        return try {
            val timestamp = java.text.SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                java.util.Locale.getDefault()
            ).format(java.util.Date())
            val fileName = "${filePrefix}_$timestamp.csv"
            val exportDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "llm_experiment_results"
            ).apply {
                mkdirs()
            }

            val file = File(exportDir, fileName)

            val sb = StringBuilder()
            sb.append(HEADER).append("\n")
            for (record in records) {
                sb.append(recordToCsvRow(record)).append("\n")
            }

            file.writeText(sb.toString(), Charsets.UTF_8)

            Log.d("DEBUG_CSV_EXPORT_DONE", "path=${file.absolutePath} rows=${records.size}")
            CsvExportResult(
                success = true,
                filePath = file.absolutePath,
                rowCount = records.size,
                errorMessage = null
            )
        } catch (e: Exception) {
            Log.e("DEBUG_CSV_EXPORT_ERROR", "Failed to export CSV: ${e.message}", e)
            CsvExportResult(
                success = false,
                filePath = null,
                rowCount = 0,
                errorMessage = e.message
            )
        }
    }

    private fun recordToCsvRow(record: TrialRecord): String {
        val fields = listOf(
            record.experimentId,
            record.sessionId,
            record.trialId,
            record.policy,
            record.selectedMode,
            record.finalAnswerSource ?: "",
            record.edgeRequestId ?: "",
            record.serverModel ?: "",
            record.inputTokens?.toString() ?: "",
            record.outputTokens?.toString() ?: "",
            record.httpStatusCode?.toString() ?: "",
            record.serverTimingJson ?: "",
            record.routerMode ?: "",
            record.routerSelectedBackend ?: "",
            record.routerQuestionLen?.toString() ?: "",
            record.routerRuleReason ?: "",
            record.queryOrder.toString(),
            record.queryId,
            record.dataset,
            record.taskType,
            record.prompt,
            record.goldAnswer,
            record.responseText ?: "",
            record.extractedAnswer ?: "",
            record.isCorrect?.toString() ?: "",
            record.confidence?.toString() ?: "",
            record.confidenceThreshold?.toString() ?: "",
            record.fallbackUsed?.toString() ?: "",
            record.success.toString(),
            record.errorType ?: "",
            record.startTimestampMs.toString(),
            record.endTimestampMs.toString(),
            record.clientLatencyMs.toString(),
            record.localLatencyMs?.toString() ?: "",
            record.edgeClientLatencyMs?.toString() ?: "",
            record.serverLatencyMs?.toString() ?: "",
            record.networkOverheadMs?.toString() ?: "",
            record.batteryPercentBefore?.toString() ?: "",
            record.batteryPercentAfter?.toString() ?: "",
            record.batteryPercentDelta?.toString() ?: "",
            record.batteryVoltageBeforeMv?.toString() ?: "",
            record.batteryVoltageAfterMv?.toString() ?: "",
            record.batteryCurrentBeforeUa?.toString() ?: "",
            record.batteryCurrentAfterUa?.toString() ?: "",
            record.batteryChargeBeforeUah?.toString() ?: "",
            record.batteryChargeAfterUah?.toString() ?: "",
            record.batteryChargeDeltaUah?.toString() ?: "",
            record.batteryTemperatureBeforeC?.toString() ?: "",
            record.batteryTemperatureAfterC?.toString() ?: "",
            record.estimatedEnergyMwh?.toString() ?: "",
            record.networkTypeBefore,
            record.networkTypeAfter,
            record.rxBytesBefore?.toString() ?: "",
            record.rxBytesAfter?.toString() ?: "",
            record.rxBytesDelta?.toString() ?: "",
            record.txBytesBefore?.toString() ?: "",
            record.txBytesAfter?.toString() ?: "",
            record.txBytesDelta?.toString() ?: "",
            record.deviceModel,
            record.androidVersion,
            record.appVersion
        )
        return fields.joinToString(",") { escapeCsvField(it) }
    }

    private fun escapeCsvField(value: String): String {
        return if (value.contains(',') || value.contains('"') ||
                   value.contains('\n') || value.contains('\r')) {
            '"' + value.replace("\"", "\"\"") + '"'
        } else {
            value
        }
    }
}

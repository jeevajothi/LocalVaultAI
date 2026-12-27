package com.localvault.ai.data.llm

import com.localvault.ai.data.model.ActionType
import com.localvault.ai.data.model.ProposedAction
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ParsedAssistantReply(
    val cleanText: String,
    val actions: List<ProposedAction>
)

object ActionParser {

    private val blockRegex = Regex(
        "```(?:localvault_action|action_json)\\s*([\\s\\S]*?)```",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawText: String): ParsedAssistantReply {
        val actions = mutableListOf<ProposedAction>()
        for (match in blockRegex.findAll(rawText)) {
            val payload = match.groupValues[1].trim()
            parsePayload(payload, actions)
        }
        val cleanText = rawText.replace(blockRegex, "").trim()
        return ParsedAssistantReply(
            cleanText = cleanText.ifEmpty { rawText.trim() },
            actions = actions
        )
    }

    private fun parsePayload(payload: String, out: MutableList<ProposedAction>) {
        runCatching {
            val trimmed = payload.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { parseObject(it, out) }
                }
            } else if (trimmed.startsWith("{")) {
                parseObject(JSONObject(trimmed), out)
            }
        }
    }

    private fun parseObject(obj: JSONObject, out: MutableList<ProposedAction>) {
        val typeStr = obj.optString("type").uppercase()
        val type = when (typeStr) {
            "CREATE_FOLDER", "MKDIR" -> ActionType.CREATE_FOLDER
            "RENAME" -> ActionType.RENAME
            "MOVE" -> ActionType.MOVE
            "TRASH", "DELETE" -> ActionType.TRASH
            "TAG", "TAGS" -> ActionType.TAG
            "ORGANIZE", "ORGANIZE_BY_TYPE" -> ActionType.ORGANIZE_BY_TYPE
            else -> return
        }

        val sources = buildList {
            val arr = obj.optJSONArray("sources") ?: obj.optJSONArray("sourcePaths")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
            obj.optString("source").takeIf { it.isNotBlank() }?.let { add(it) }
        }

        val tags = buildList {
            val arr = obj.optJSONArray("tags")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }

        val title = obj.optString("title").ifBlank { type.label }
        val desc = obj.optString("description").ifBlank { "Suggested by local AI model" }
        val target = obj.optString("targetPath").ifBlank { obj.optString("target") }.takeIf { it.isNotBlank() }
        val newName = obj.optString("newName").takeIf { it.isNotBlank() }

        out.add(
            ProposedAction(
                id = UUID.randomUUID().toString(),
                type = type,
                title = title,
                description = desc,
                sourcePaths = sources,
                targetPath = target,
                newName = newName,
                tags = tags
            )
        )
    }
}

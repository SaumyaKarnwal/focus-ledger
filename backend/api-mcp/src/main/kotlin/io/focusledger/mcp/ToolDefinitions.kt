package io.focusledger.mcp

import io.focusledger.core.episode.Emotion
import io.focusledger.core.episode.EpisodeTrigger
import io.focusledger.core.ledger.FocusMode
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal const val LIST_NODES = "list_nodes"
internal const val CREATE_NODE = "create_node"
internal const val START_CYCLE = "start_cycle"
internal const val STOP_CYCLE = "stop_cycle"
internal const val GET_RUNNING_CYCLE = "get_running_cycle"
internal const val LOG_CYCLE = "log_cycle"
internal const val FILE_CYCLE = "file_cycle"
internal const val SET_ESTIMATE = "set_estimate"
internal const val LIST_FEATURES = "list_features"
internal const val LIST_CYCLES = "list_cycles"
internal const val LOG_EPISODE = "log_episode"
internal const val END_EPISODE = "end_episode"
internal const val LIST_EPISODES = "list_episodes"
internal const val UPDATE_NODE = "update_node"
internal const val DELETE_EPISODE = "delete_episode"
internal const val UPDATE_CYCLE = "update_cycle"
internal const val DELETE_CYCLE = "delete_cycle"

// The agent's model reads these descriptions on every turn, so they stay short.
internal val toolDefinitions: List<ToolDefinition> =
    listOf(
        ToolDefinition(
            name = LIST_NODES,
            description =
                "The user's work tree with the time per node for a period, estimate progress, " +
                    "the Inbox cycles, the running cycle, and the total. Use it to find node paths.",
            properties =
                properties {
                    string("period", "today (default) or this_week (weeks start on Monday).")
                    string("start", "Instead of period: the start, ISO 8601.")
                    string("end", "Instead of period: the end (excluded), ISO 8601.")
                    boolean("include_closed", "Also list closed nodes. Default false.")
                    timeZone()
                },
            required = emptyList(),
            readOnly = true,
        ),
        ToolDefinition(
            name = CREATE_NODE,
            description = "Creates a node under a parent node, or at the root.",
            properties =
                properties {
                    string("name", "The new node's name.")
                    string("parent_path", "The parent's path, for example \"Book / Chapter 1\".")
                    string("parent_id", "Instead of parent_path: the parent's node_id.")
                    requestId()
                },
            required = listOf("name"),
            readOnly = false,
        ),
        ToolDefinition(
            name = START_CYCLE,
            description =
                "Starts a timed cycle now. Leave out the node to start it in the Inbox. " +
                    "Only one cycle runs at a time.",
            properties =
                properties {
                    node()
                    mode()
                    integer(
                        "minutes",
                        "The planned length. Default: the user's setting for the mode.",
                    )
                    boolean(
                        "stopwatch",
                        "True starts a stopwatch with no planned length (feature stopwatch). " +
                            "Leave out minutes.",
                    )
                    requestId()
                    timeZone()
                },
            required = listOf("mode"),
            readOnly = false,
        ),
        ToolDefinition(
            name = STOP_CYCLE,
            description =
                "Stops the running cycle and logs the minutes so far, at least 1 and at most " +
                    "the planned length.",
            properties = properties { timeZone() },
            required = emptyList(),
            readOnly = false,
        ),
        ToolDefinition(
            name = GET_RUNNING_CYCLE,
            description = "The running cycle and the time left.",
            properties = properties { timeZone() },
            required = emptyList(),
            readOnly = true,
        ),
        ToolDefinition(
            name = LOG_CYCLE,
            description = "Logs finished work by hand. Leave out the node to log it to the Inbox.",
            properties =
                properties {
                    node()
                    mode()
                    string(
                        "start",
                        "When the work started, ISO 8601. A time with no offset is read in time_zone.",
                    )
                    integer("minutes", "How long the work took, 1 to 1440.")
                    requestId()
                    timeZone()
                },
            required = listOf("mode", "start", "minutes"),
            readOnly = false,
        ),
        ToolDefinition(
            name = FILE_CYCLE,
            description =
                "Files an Inbox cycle to a node. list_nodes shows the Inbox cycle IDs. " +
                    "A cycle is filed once.",
            properties =
                properties {
                    string("cycle_id", "The Inbox cycle's cycle_id.")
                    node()
                    timeZone()
                },
            required = listOf("cycle_id"),
            readOnly = false,
        ),
        ToolDefinition(
            name = SET_ESTIMATE,
            description =
                "Sets a node's estimate for one mode, as a number of cycles. " +
                    "The other modes keep their estimates. 0 cycles clears the mode.",
            properties =
                properties {
                    node()
                    mode()
                    integer("cycles", "The number of cycles.")
                    integer(
                        "cycle_minutes",
                        "The length of one cycle. Default: the current estimate, else the user's setting.",
                    )
                },
            required = listOf("mode", "cycles"),
            readOnly = false,
        ),
        ToolDefinition(
            name = UPDATE_NODE,
            description =
                "Marks a node done (completed true) or open again, renames it, or moves it. " +
                    "Done closes every open node under it. Nothing is deleted.",
            properties =
                properties {
                    node()
                    boolean("completed", "True marks it done; false reopens it.")
                    string("name", "A new name.")
                    string("parent_path", "Move it under this node.")
                    string("parent_id", "Instead of parent_path: the new parent's node_id.")
                    boolean("to_root", "True moves it to the top level.")
                },
            required = emptyList(),
            readOnly = false,
        ),
        ToolDefinition(
            name = UPDATE_CYCLE,
            description =
                "Corrects a cycle: its node (or inbox), mode, start, or minutes. Get a yes first.",
            properties =
                properties {
                    string("cycle_id", "The cycle_id from list_cycles or list_nodes.")
                    node()
                    boolean("inbox", "True moves the cycle to the Inbox.")
                    string("mode", "The new mode: deep_focus, execution, or shallow.")
                    string("start", "The new start, ISO 8601. Only for a logged cycle.")
                    integer("minutes", "The new length, 1 to 1440.")
                    timeZone()
                },
            required = listOf("cycle_id"),
            readOnly = false,
        ),
        ToolDefinition(
            name = DELETE_CYCLE,
            description = "Deletes a cycle: it no longer counts in any total. Get a yes first.",
            properties = properties { string("cycle_id", "The cycle_id from list_cycles.") },
            required = listOf("cycle_id"),
            readOnly = false,
        ),
        ToolDefinition(
            name = LIST_FEATURES,
            description = "The extra features that are on for this account.",
            properties = properties {},
            required = emptyList(),
            readOnly = true,
        ),
        ToolDefinition(
            name = LIST_CYCLES,
            description =
                "One line per cycle in a period: start, node path, mode, minutes, and the planned " +
                    "length or stopwatch. Give a node to list only it and its descendants.",
            properties =
                properties {
                    period()
                    node()
                    timeZone()
                },
            required = emptyList(),
            readOnly = true,
        ),
        ToolDefinition(
            name = LOG_EPISODE,
            description =
                "Records an emotional episode (feature episodes). Without start, it starts now " +
                    "and stays open until end_episode. With start and end, it logs a past one.",
            properties =
                properties {
                    enumeration("emotion", Emotion.entries.map { it.label }, "The emotion.")
                    string("start", "When it started, ISO 8601. Default: now.")
                    string("end", "When it ended, ISO 8601. Leave out for an open episode.")
                    integer("intensity", "Optional: 1 (mild) to 5 (strong).")
                    enumeration(
                        "trigger",
                        EpisodeTrigger.entries.map { it.label },
                        "Optional: what set it off.",
                    )
                    string("note", "Optional: why, in the user's words.")
                    string("helped", "Optional: what helped.")
                    requestId()
                    timeZone()
                },
            required = listOf("emotion"),
            readOnly = false,
        ),
        ToolDefinition(
            name = END_EPISODE,
            description =
                "Ends the open episode (feature episodes). A note is added after the earlier note.",
            properties =
                properties {
                    string("end", "When it ended, ISO 8601. Default: now.")
                    integer("intensity", "Optional: 1 (mild) to 5 (strong).")
                    enumeration(
                        "trigger",
                        EpisodeTrigger.entries.map { it.label },
                        "Optional: what set it off.",
                    )
                    string("note", "Optional: more of why.")
                    string("helped", "Optional: what helped.")
                    timeZone()
                },
            required = emptyList(),
            readOnly = false,
        ),
        ToolDefinition(
            name = DELETE_EPISODE,
            description =
                "Deletes an episode (feature episodes): it no longer shows anywhere. " +
                    "Get a yes first.",
            properties = properties { string("episode_id", "The episode_id from list_episodes.") },
            required = listOf("episode_id"),
            readOnly = false,
        ),
        ToolDefinition(
            name = LIST_EPISODES,
            description =
                "The episodes in a period (feature episodes), then the count, total time, and " +
                    "counts per emotion, trigger, and part of day.",
            properties =
                properties {
                    period()
                    timeZone()
                },
            required = emptyList(),
            readOnly = true,
        ),
    )

private fun properties(block: JsonObjectBuilder.() -> Unit) = buildJsonObject(block)

private fun JsonObjectBuilder.property(name: String, type: String, description: String) =
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }

private fun JsonObjectBuilder.string(name: String, description: String) =
    property(name, "string", description)

private fun JsonObjectBuilder.integer(name: String, description: String) =
    property(name, "integer", description)

private fun JsonObjectBuilder.boolean(name: String, description: String) =
    property(name, "boolean", description)

private fun JsonObjectBuilder.node() {
    string(
        "node_path",
        "The node's path, for example \"Book / Chapter 1\". A name alone also works. " +
            "Write a \"/\" inside a name as \"//\".",
    )
    string("node_id", "Instead of node_path: the node_id.")
}

private fun JsonObjectBuilder.mode() =
    putJsonObject("mode") {
        put("type", "string")
        putJsonArray("enum") { FocusMode.entries.forEach { add(it.argument) } }
        put("description", "The work mode.")
    }

private fun JsonObjectBuilder.period() {
    string("period", "today (default) or this_week (weeks start on Monday).")
    string("start", "Instead of period: the start, ISO 8601.")
    string("end", "Instead of period: the end (excluded), ISO 8601.")
}

private fun JsonObjectBuilder.enumeration(name: String, values: List<String>, description: String) =
    putJsonObject(name) {
        put("type", "string")
        putJsonArray("enum") { values.forEach { add(it) } }
        put("description", description)
    }

private fun JsonObjectBuilder.requestId() =
    string(
        "request_id",
        "Optional. Send the same value on a retry, and the call creates nothing twice.",
    )

private fun JsonObjectBuilder.timeZone() =
    string("time_zone", "An IANA zone such as Asia/Kolkata, for times in and out. Default UTC.")

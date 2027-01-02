package io.inkrealm.app.flow

import org.json.JSONArray
import org.json.JSONObject

/** 连线传递的数据类型，类型一致才能接。 */
enum class Port { TEXT, MODEL, IMAGE }

data class Input(val name: String, val label: String, val type: Port, val required: Boolean = true)

enum class NodeType(val label: String, val inputs: List<Input>, val output: Port?) {
    PROMPT("提示词", emptyList(), Port.TEXT),
    IMAGE("当前画布图片", emptyList(), Port.IMAGE),
    MODEL("模型", emptyList(), Port.MODEL),
    LORA("LoRA", listOf(Input("model", "模型", Port.MODEL)), Port.MODEL),
    MODE("画质模式", listOf(Input("model", "模型", Port.MODEL)), Port.MODEL),
    GENERATE(
        "出图",
        listOf(Input("model", "模型", Port.MODEL), Input("prompt", "提示词", Port.TEXT), Input("negative", "反向提示词", Port.TEXT, false), Input("image", "参考图", Port.IMAGE, false)),
        Port.IMAGE,
    ),
    REFINE(
        "图生图精修",
        listOf(Input("model", "模型", Port.MODEL), Input("prompt", "提示词", Port.TEXT), Input("negative", "反向提示词", Port.TEXT, false), Input("image", "图片", Port.IMAGE)),
        Port.IMAGE,
    ),
    UPSCALE("超分", listOf(Input("image", "图片", Port.IMAGE)), Port.IMAGE),
    SAVE("保存到相册", listOf(Input("image", "图片", Port.IMAGE)), null),
}

data class Node(val id: Int, val type: NodeType, val x: Float, val y: Float, val params: Map<String, String> = emptyMap())

/** 一根线：from 节点的输出接到 to 节点名为 input 的输入。 */
data class Link(val from: Int, val to: Int, val input: String)

const val NODE_WIDTH = 220f
const val NODE_HEADER = 34f
const val NODE_ROW = 28f
const val NODE_WIDGET = 36f
const val NODE_TEXT = 96f
const val NODE_PADDING = 8f
const val NODE_PREVIEW = 180f
private const val NODE_GAP = 40f

/** 节点上直接显示的参数：键名。 */
val NodeType.widgets: List<String>
    get() = when (this) {
        NodeType.PROMPT -> listOf("text")
        NodeType.MODEL -> listOf("model")
        NodeType.LORA -> listOf("lora", "weight")
        NodeType.MODE -> listOf("mode")
        NodeType.GENERATE -> listOf("size", "steps", "cfg", "seed")
        NodeType.REFINE -> listOf("size", "steps", "cfg", "seed", "strength")
        else -> emptyList()
    }

data class Graph(val nodes: List<Node>, val links: List<Link>) {
    fun node(id: Int) = nodes.firstOrNull { it.id == id }

    /** 能否连线：类型一致且不会绕成环。 */
    fun accepts(from: Int, to: Int, input: String): Boolean {
        val source = node(from)?.type?.output ?: return false
        val target = node(to)?.type?.inputs?.firstOrNull { it.name == input } ?: return false
        return source == target.type && from != to && !depends(from, to)
    }

    private fun depends(node: Int, on: Int): Boolean = links.any { it.to == node && (it.from == on || depends(it.from, on)) }

    fun connect(from: Int, to: Int, input: String) =
        if (accepts(from, to, input)) copy(links = links.filterNot { it.to == to && it.input == input } + Link(from, to, input)) else this

    fun remove(id: Int) = Graph(nodes.filterNot { it.id == id }, links.filterNot { it.from == id || it.to == id })

    fun add(type: NodeType, x: Float, y: Float) = copy(nodes = nodes + Node((nodes.maxOfOrNull { it.id } ?: 0) + 1, type, x, y))

    /**
     * 执行顺序：从末端节点往回找依赖。没接到任何末端链路上的节点不运行。
     * 缺少必接输入时返回缺口。
     */
    fun order(): Pair<List<Node>, Pair<Node, Input>?> {
        val sinks = nodes.filter { n -> links.none { it.from == n.id } && (n.type.output == null || n.type.output == Port.IMAGE) && n.type != NodeType.IMAGE }
        val done = LinkedHashMap<Int, Node>()
        var missing: Pair<Node, Input>? = null
        fun visit(n: Node) {
            if (n.id in done) return
            n.type.inputs.forEach { input ->
                val link = links.firstOrNull { it.to == n.id && it.input == input.name }
                if (link != null) node(link.from)?.let(::visit)
                else if (input.required && missing == null) missing = n to input
            }
            done[n.id] = n
        }
        sinks.forEach(::visit)
        return done.values.toList() to missing
    }

    /** 节点高度（dp），排版和“适应屏幕”用。 */
    fun height(node: Node, preview: Boolean = false): Float =
        NODE_HEADER + maxOf(node.type.inputs.size, 1) * NODE_ROW + NODE_PADDING +
            node.type.widgets.sumOf { (if (it == "text") NODE_TEXT else NODE_WIDGET).toDouble() }.toFloat() +
            if (preview) NODE_PREVIEW else 0f

    /** 和电脑上一样从左到右排：按依赖层级分列，同列上下叠放。 */
    fun arrange(previews: Set<Int> = emptySet()): Graph {
        val depth = HashMap<Int, Int>()
        fun depthOf(id: Int): Int = depth.getOrPut(id) { links.filter { it.to == id }.maxOfOrNull { depthOf(it.from) + 1 } ?: 0 }
        val placed = HashMap<Int, Node>()
        nodes.groupBy { depthOf(it.id) }.toSortedMap().values.forEachIndexed { column, layer ->
            var y = 0f
            layer.forEach { n ->
                placed[n.id] = n.copy(x = column * (NODE_WIDTH + NODE_GAP), y = y)
                y += height(n, n.id in previews) + NODE_GAP / 2
            }
        }
        return copy(nodes = nodes.map { placed.getValue(it.id) })
    }

    fun toJson(): String = JSONObject()
        .put("nodes", JSONArray(nodes.map { JSONObject().put("id", it.id).put("type", it.type.name).put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("params", JSONObject(it.params)) }))
        .put("links", JSONArray(links.map { JSONObject().put("from", it.from).put("to", it.to).put("input", it.input) }))
        .toString()

    companion object {
        fun fromJson(text: String): Graph {
            val o = JSONObject(text)
            val n = o.getJSONArray("nodes")
            val l = o.getJSONArray("links")
            return Graph(
                (0 until n.length()).map { n.getJSONObject(it) }.map { j ->
                    val p = j.getJSONObject("params")
                    Node(j.getInt("id"), NodeType.valueOf(j.getString("type")), j.getDouble("x").toFloat(), j.getDouble("y").toFloat(), p.keys().asSequence().associateWith(p::getString))
                },
                (0 until l.length()).map { l.getJSONObject(it) }.map { Link(it.getInt("from"), it.getInt("to"), it.getString("input")) },
            )
        }

        /** 模板：基础出图，可选超分和精修。 */
        fun template(refine: Boolean, upscale: Boolean): Graph {
            val nodes = mutableListOf(Node(1, NodeType.MODEL, 16f, 16f), Node(2, NodeType.PROMPT, 16f, 170f), Node(3, NodeType.GENERATE, 250f, 60f))
            val links = mutableListOf(Link(1, 3, "model"), Link(2, 3, "prompt"))
            var last = 3
            fun chain(type: NodeType) {
                val id = nodes.size + 1
                nodes += Node(id, type, 16f + (id % 2) * 234f, 340f + (id - 4) * 190f)
                links += Link(last, id, "image")
                last = id
            }
            if (upscale) chain(NodeType.UPSCALE)
            if (refine) {
                chain(NodeType.REFINE)
                links += Link(1, last, "model")
                links += Link(2, last, "prompt")
            }
            chain(NodeType.SAVE)
            return Graph(nodes, links).arrange()
        }
    }
}

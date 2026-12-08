package app.tokkie.games

import kotlin.random.Random

enum class Dir(val dx: Int, val dy: Int) {
    UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);

    fun opposite(d: Dir) = dx == -d.dx && dy == -d.dy

    /** A quarter turn: clockwise is a right turn from the snake's point of view. */
    fun turned(clockwise: Boolean): Dir =
        when (this) {
            UP -> if (clockwise) RIGHT else LEFT
            RIGHT -> if (clockwise) DOWN else UP
            DOWN -> if (clockwise) LEFT else RIGHT
            LEFT -> if (clockwise) UP else DOWN
        }
}

data class Cell(val x: Int, val y: Int)

data class SnakeStep(val ate: Boolean, val died: Boolean)

/**
 * Beat Snake rules: the snake moves one cell per step (the screen steps it on the song's beat
 * grid), turns are queued (at most two) and can't reverse, walls and the body are fatal.
 */
class SnakeGame(val cols: Int, val rows: Int, private val random: Random) {
    val body = ArrayDeque<Cell>()
    var dir = Dir.RIGHT; private set
    private val queued = ArrayDeque<Dir>()
    var food: Cell; private set
    var alive = true; private set
    var eaten = 0; private set
    var steps = 0; private set

    init {
        val y = rows / 2
        for (x in 3 downTo 1) body.addLast(Cell(x, y))
        food = spawnFood()
    }

    val head get() = body.first()

    /** Where the snake will be heading once its queued turns are taken. */
    val heading get() = queued.lastOrNull() ?: dir

    /** Queues a turn; returns false if it would reverse or repeat the direction. */
    fun turn(d: Dir): Boolean {
        val last = queued.lastOrNull() ?: dir
        if (d == last || d.opposite(last) || queued.size >= 2) return false
        queued.addLast(d)
        return true
    }

    fun step(): SnakeStep {
        if (!alive) return SnakeStep(false, true)
        queued.removeFirstOrNull()?.let { dir = it }
        val next = Cell(head.x + dir.dx, head.y + dir.dy)
        val ate = next == food
        val tailMoves = !ate
        val hitsBody = body.withIndex().any { (i, c) -> c == next && !(tailMoves && i == body.size - 1) }
        if (next.x !in 0 until cols || next.y !in 0 until rows || hitsBody) {
            alive = false
            return SnakeStep(false, true)
        }
        body.addFirst(next)
        if (ate) {
            eaten++
            if (body.size < cols * rows) food = spawnFood()
        } else {
            body.removeLast()
        }
        steps++
        return SnakeStep(ate, false)
    }

    private fun spawnFood(): Cell {
        val taken = body.toHashSet()
        val free = ArrayList<Cell>(cols * rows - taken.size)
        for (y in 0 until rows) for (x in 0 until cols) Cell(x, y).let { if (it !in taken) free += it }
        return free[random.nextInt(free.size)]
    }

    /** For tests: place the food. */
    internal fun putFood(c: Cell) {
        food = c
    }
}

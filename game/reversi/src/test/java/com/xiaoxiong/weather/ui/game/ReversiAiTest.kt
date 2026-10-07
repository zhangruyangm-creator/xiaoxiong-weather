package com.xiaoxiong.weather.ui.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReversiAiTest {
    @Test
    fun search_takesAvailableCorner() {
        // (0,0) 对白方合法（(0,1) 黑、(0,2) 白）；好棋手必取角，根节点符号若反了会避开它
        val board = IntArray(REVERSI_CELLS)
        board[reversiIndex(0, 1)] = REVERSI_BLACK
        board[reversiIndex(0, 2)] = REVERSI_WHITE
        board[reversiIndex(3, 3)] = REVERSI_WHITE
        board[reversiIndex(3, 4)] = REVERSI_BLACK
        assertEquals(reversiIndex(0, 0), reversiChooseAiMove(board, ReversiDifficulty.NORMAL))
    }

    @Test
    fun search_beatsGreedyBaseline() {
        // 白=搜索(NORMAL)，黑=贪心(吃最多子)。符号正确时白应明显取胜；符号反了会惨败
        val board =
            playGame(
                whiteMove = { reversiChooseAiMove(it, ReversiDifficulty.NORMAL) },
                blackMove = { b ->
                    reversiLegalMoves(b, REVERSI_BLACK)
                        .maxByOrNull { it.flips + reversiCornerBonus(it.index) }
                        ?.index
                },
            )
        val black = reversiCount(board, REVERSI_BLACK)
        val white = reversiCount(board, REVERSI_WHITE)
        assertTrue("搜索白应胜过贪心黑，实际 黑=$black 白=$white", white > black)
    }

    @Test
    fun chooseAiMove_returnsNullWhenWhiteHasNoMoves() {
        // 仅剩黑子的局面：白方无子可下
        val board = IntArray(REVERSI_CELLS)
        board[reversiIndex(0, 0)] = REVERSI_BLACK
        assertEquals(null, reversiChooseAiMove(board, ReversiDifficulty.NORMAL))
    }

    @Test
    fun beginner_greedyPrefersCornerOverMoreFlips() {
        // 入门档为真贪心：角（+100）主导，即使翻子更少也取角
        val board = IntArray(REVERSI_CELLS)
        board[reversiIndex(0, 1)] = REVERSI_BLACK
        board[reversiIndex(0, 2)] = REVERSI_WHITE
        board[reversiIndex(5, 1)] = REVERSI_BLACK
        board[reversiIndex(5, 2)] = REVERSI_BLACK
        board[reversiIndex(5, 3)] = REVERSI_BLACK
        board[reversiIndex(5, 4)] = REVERSI_WHITE
        // 合法着：(0,0) 翻 1 + 角 100 = 101；(5,0) 翻 3 = 3 → 真贪心取角
        assertEquals(2, reversiLegalMoves(board, REVERSI_WHITE).size)
        assertEquals(reversiIndex(0, 0), reversiChooseAiMove(board, ReversiDifficulty.BEGINNER))
    }

    @Test
    fun beginner_greedyTakesMaxFlipsWhenNoCorner() {
        // 无角可取时取翻子最多者：(3,1) 翻 3；(5,4) 翻 2
        val board = IntArray(REVERSI_CELLS)
        board[reversiIndex(3, 2)] = REVERSI_BLACK
        board[reversiIndex(3, 3)] = REVERSI_BLACK
        board[reversiIndex(3, 4)] = REVERSI_BLACK
        board[reversiIndex(3, 5)] = REVERSI_WHITE
        board[reversiIndex(5, 5)] = REVERSI_BLACK
        board[reversiIndex(5, 6)] = REVERSI_BLACK
        board[reversiIndex(5, 7)] = REVERSI_WHITE
        assertEquals(2, reversiLegalMoves(board, REVERSI_WHITE).size)
        assertEquals(reversiIndex(3, 1), reversiChooseAiMove(board, ReversiDifficulty.BEGINNER))
    }

    @Test
    fun flipsIfMove_outOfRangeIndexIsNotLegal() {
        val board = reversiInitialBoard()
        assertEquals(0, reversiFlipsIfMove(board, -1, REVERSI_BLACK))
        assertEquals(0, reversiFlipsIfMove(board, REVERSI_CELLS, REVERSI_BLACK))
    }

    @Test
    fun exactEndgame_onOneEmpty_playsTheOnlyMove() {
        val board = IntArray(REVERSI_CELLS) { REVERSI_WHITE }
        board[reversiIndex(0, 0)] = REVERSI_EMPTY
        board[reversiIndex(0, 1)] = REVERSI_BLACK
        board[reversiIndex(0, 2)] = REVERSI_WHITE
        assertEquals(1, reversiEmptyCount(board))
        // 浅档也会因空位 ≤12 走精确终局
        assertEquals(reversiIndex(0, 0), reversiChooseAiMove(board, ReversiDifficulty.EASY))
    }

    @Test
    fun exactEndgame_picksHigherTerminalDiscCount() {
        // 两处可下：角 (0,0) 终局白子更多；贪心可能更想翻另一处。精确解必须取角。
        val board = IntArray(REVERSI_CELLS) { REVERSI_WHITE }
        board[reversiIndex(0, 0)] = REVERSI_EMPTY
        board[reversiIndex(0, 1)] = REVERSI_BLACK
        board[reversiIndex(0, 2)] = REVERSI_WHITE
        board[reversiIndex(2, 2)] = REVERSI_EMPTY
        board[reversiIndex(2, 3)] = REVERSI_BLACK
        board[reversiIndex(2, 4)] = REVERSI_WHITE
        assertTrue(reversiEmptyCount(board) <= REVERSI_ENDGAME_EMPTIES)
        val corner = reversiIndex(0, 0)
        assertTrue(reversiFlipsIfMove(board, corner, REVERSI_WHITE) > 0)
        assertEquals(corner, reversiChooseAiMove(board, ReversiDifficulty.NORMAL))
    }

    @Test
    fun search_rootAlphaPassing_matchesPureMinimaxReference() {
        // 根节点 alpha 传递正确性：带传递的 reversiChooseAiMove 必须与无剪枝纯 minimax
        // 参考实现（同排序/同深度/同终局分量纲/同评估）选出相同最优着（fail-soft 等价性）。
        // 中局（非精确终局，深度截断）× 两档深度
        for (plies in listOf(4, 8)) {
            val board = playOpeningPlies(plies)
            for (difficulty in listOf(ReversiDifficulty.EASY, ReversiDifficulty.NORMAL)) {
                val expected = referenceChooseMove(board.copyOf(), difficulty)
                val actual = reversiChooseAiMove(board.copyOf(), difficulty)
                assertEquals("中局 $plies 手 $difficulty：alpha 传递改变了最优着", expected, actual)
            }
        }
        // 残局（8 空位，精确终局；参考节点数远低于预算上限，预算不生效）
        val endgame = playOpeningPlies(REVERSI_CELLS - 4 - 8)
        assertEquals(8, reversiEmptyCount(endgame))
        for (difficulty in listOf(ReversiDifficulty.NORMAL, ReversiDifficulty.MASTER)) {
            val expected = referenceChooseMove(endgame.copyOf(), difficulty)
            val actual = reversiChooseAiMove(endgame.copyOf(), difficulty)
            assertEquals("残局 $difficulty：alpha 传递改变了最优着", expected, actual)
        }
    }

    /** 从初始局面确定性走 [plies] 手（双方轮流取首个合法着），返回棋盘。 */
    private fun playOpeningPlies(plies: Int): IntArray {
        val board = reversiInitialBoard()
        var turn = REVERSI_BLACK
        var played = 0
        while (played < plies && !reversiIsGameOver(board)) {
            val moves = reversiLegalMoves(board, turn)
            if (moves.isEmpty()) {
                turn = reversiOpponent(turn)
                continue
            }
            reversiApplyMove(board, moves.first().index, turn)
            played++
            turn = reversiOpponent(turn)
        }
        check(played == plies) { "首合法着对局在 $plies 手前提前结束（$played）" }
        return board
    }

    // ── 无剪枝纯 minimax 参考实现：复刻 reversiMinimax 结构，仅去掉 alpha-beta 剪枝与节点预算
    // （测试局面保证精确终局节点数远低于预算，预算不影响结果）──

    /** 与 ReversiLogic.reversiSquareWeight 相同的几何权重（private 不可见，此处复刻）。 */
    private fun referenceSquareWeight(index: Int): Int {
        val r = minOf(reversiRow(index), REVERSI_SIZE - 1 - reversiRow(index))
        val c = minOf(reversiCol(index), REVERSI_SIZE - 1 - reversiCol(index))
        val inner = minOf(r, c)
        val outer = maxOf(r, c)
        return when {
            inner == 0 && outer == 0 -> 80
            inner == 0 && outer == 1 -> -4
            inner == 1 && outer == 1 -> -8
            inner == 0 && outer == 2 -> 8
            inner == 0 -> 6
            inner == 1 -> -2
            inner == 2 -> 2
            else -> 0
        }
    }

    private fun referenceSortedMoves(
        board: IntArray,
        color: Int,
    ): List<ReversiMove> {
        val moves = reversiLegalMoves(board, color)
        if (moves.size <= 1) return moves
        return moves.sortedByDescending { reversiCornerBonus(it.index) * 4 + referenceSquareWeight(it.index) }
    }

    private fun referenceMinimax(
        board: IntArray,
        depth: Int,
        turn: Int,
        exactThreshold: Int,
    ): Int {
        // 与生产一致：一旦进入精确终局（空位 <= 阈值）就不再递减深度；空位只减不增，语义等价
        val inExact = reversiEmptyCount(board) <= exactThreshold
        if (reversiIsGameOver(board)) {
            val discDiff = reversiCount(board, REVERSI_WHITE) - reversiCount(board, REVERSI_BLACK)
            return when {
                discDiff > 0 -> REVERSI_WIN_BASE + discDiff
                discDiff < 0 -> -REVERSI_WIN_BASE + discDiff
                else -> 0
            }
        }
        if (!inExact && depth <= 0) return reversiEvaluate(board, REVERSI_WHITE)
        val moves = referenceSortedMoves(board, turn)
        val nextDepth = if (inExact) depth else depth - 1
        if (moves.isEmpty()) return referenceMinimax(board, nextDepth, reversiOpponent(turn), exactThreshold)
        var best = if (turn == REVERSI_WHITE) Int.MIN_VALUE / 2 else Int.MAX_VALUE / 2
        for (move in moves) {
            val child = board.copyOf()
            reversiApplyMove(child, move.index, turn)
            val score = referenceMinimax(child, nextDepth, reversiOpponent(turn), exactThreshold)
            best = if (turn == REVERSI_WHITE) maxOf(best, score) else minOf(best, score)
        }
        return best
    }

    /** 复刻 reversiChooseAiMove 的搜索路径（非 greedyOnly 档位），但根节点全窗 + 内部无剪枝。 */
    private fun referenceChooseMove(
        board: IntArray,
        difficulty: ReversiDifficulty,
    ): Int? {
        val moves = referenceSortedMoves(board, REVERSI_WHITE)
        if (moves.isEmpty()) return null
        val exactThreshold = reversiEndgameEmpties(difficulty)
        var bestScore = Int.MIN_VALUE
        var best: Int? = null
        for (move in moves) {
            val child = board.copyOf()
            reversiApplyMove(child, move.index, REVERSI_WHITE)
            val score = referenceMinimax(child, difficulty.searchDepth - 1, REVERSI_BLACK, exactThreshold)
            if (score > bestScore) {
                bestScore = score
                best = move.index
            }
        }
        return best ?: moves.first().index
    }

    private fun playGame(
        whiteMove: (IntArray) -> Int?,
        blackMove: (IntArray) -> Int?,
    ): IntArray {
        val board = reversiInitialBoard()
        var turn = REVERSI_BLACK
        var guard = 0
        while (!reversiIsGameOver(board) && guard++ < 200) {
            if (reversiLegalMoves(board, turn).isEmpty()) {
                turn = reversiOpponent(turn)
                continue
            }
            val mv = if (turn == REVERSI_WHITE) whiteMove(board) else blackMove(board)
            if (mv == null) {
                turn = reversiOpponent(turn)
                continue
            }
            reversiApplyMove(board, mv, turn)
            turn = reversiOpponent(turn)
        }
        return board
    }
}

package com.xiaoxiong.weather.ui.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GomokuLogicTest {
    @Test
    fun win_detectsFiveInRow() {
        val board = gomokuInitialBoard()
        val row = 7
        for (c in 0 until 5) {
            board[gomokuIndex(row, c)] = GOMOKU_BLACK
        }
        assertEquals(GomokuOutcome.BLACK_WIN, gomokuOutcome(board))
    }

    @Test
    fun chooseAiMove_returnsWinWhenAvailable() {
        val board = gomokuInitialBoard()
        val row = 7
        for (c in 0 until 4) {
            board[gomokuIndex(row, c)] = GOMOKU_WHITE
        }
        board[gomokuIndex(row, 10)] = GOMOKU_BLACK
        val move = gomokuChooseAiMove(board, GomokuDifficulty.NORMAL)
        assertEquals(gomokuIndex(row, 4), move)
    }

    @Test
    fun candidateMoves_startAtCenter() {
        val board = gomokuInitialBoard()
        assertEquals(listOf(gomokuIndex(7, 7)), gomokuCandidateMoves(board))
    }

    @Test
    fun chooseAiMove_blocksOpenThree() {
        // 黑方 row7 有活三(5,6,7):白方不封堵则黑方成活四必胜。搜索需选出封堵点,
        // 覆盖不走 findImmediateWin 捷径的 minimax 分支(根节点符号回归测试)。
        val board = gomokuInitialBoard()
        board[gomokuIndex(7, 5)] = GOMOKU_BLACK
        board[gomokuIndex(7, 6)] = GOMOKU_BLACK
        board[gomokuIndex(7, 7)] = GOMOKU_BLACK
        board[gomokuIndex(6, 6)] = GOMOKU_WHITE
        board[gomokuIndex(8, 8)] = GOMOKU_WHITE
        val move = gomokuChooseAiMove(board, GomokuDifficulty.NORMAL)
        val blocks = setOf(gomokuIndex(7, 4), gomokuIndex(7, 8))
        assertTrue("AI 未封堵黑方活三,实际落子:$move", move in blocks)
    }

    @Test
    fun findImmediateWin_detectsMustBlock() {
        val board = gomokuInitialBoard()
        val row = 7
        for (c in 0 until 4) {
            board[gomokuIndex(row, c)] = GOMOKU_BLACK
        }
        val blackKill = gomokuFindImmediateWin(board, GOMOKU_BLACK)
        assertEquals(gomokuIndex(row, 4), blackKill)
    }

    @Test
    fun beginner_isDeterministicForSameBoard() {
        val board = gomokuInitialBoard()
        board[gomokuIndex(7, 7)] = GOMOKU_BLACK
        board[gomokuIndex(7, 8)] = GOMOKU_BLACK
        board[gomokuIndex(6, 7)] = GOMOKU_BLACK
        board[gomokuIndex(7, 6)] = GOMOKU_WHITE
        board[gomokuIndex(8, 7)] = GOMOKU_WHITE
        board[gomokuIndex(6, 6)] = GOMOKU_WHITE
        val first = gomokuChooseAiMove(board, GomokuDifficulty.BEGINNER)
        val second = gomokuChooseAiMove(board.copyOf(), GomokuDifficulty.BEGINNER)
        assertEquals(first, second)
        assertTrue(first != null && first in gomokuCandidateMoves(board))
    }

    @Test
    fun difficulty_strengthIsMonotonic() {
        // 高阶档位不应出现"深度/候选数更低"（否则更高档反而更弱）
        val tiers =
            listOf(
                GomokuDifficulty.HARD,
                GomokuDifficulty.MASTER,
                GomokuDifficulty.EXPERT,
            )
        assertTrue(tiers.zipWithNext().all { (a, b) -> a.searchDepth <= b.searchDepth })
        assertTrue(tiers.zipWithNext().all { (a, b) -> a.topMoves <= b.topMoves })
        assertTrue(GomokuDifficulty.MASTER.searchDepth > GomokuDifficulty.HARD.searchDepth)
        assertTrue(GomokuDifficulty.MASTER.searchRadius >= 3)
        assertTrue(GomokuDifficulty.EXPERT.topMoves > GomokuDifficulty.MASTER.topMoves)
    }

    @Test
    fun search_beatsGreedyBaseline() {
        // 确定性强度回归：白=EXPERT(深度5)、黑=贪心 1 层。
        // 根节点符号 / 评估 / 深度任一出错都可能让白在此局落败——用于锁死回归。
        val outcome =
            playGomoku(
                whiteMove = { gomokuChooseAiMove(it, GomokuDifficulty.EXPERT) },
                blackMove = { b -> gomokuRankedMoves(b, GOMOKU_BLACK, 1).firstOrNull() },
            )
        assertEquals(GomokuOutcome.WHITE_WIN, outcome)
    }

    @Test
    fun vcf_findsForcedWinWhenOpenThreeAvailable() {
        val board = gomokuInitialBoard()
        board[gomokuIndex(7, 4)] = GOMOKU_WHITE
        board[gomokuIndex(7, 5)] = GOMOKU_WHITE
        board[gomokuIndex(7, 6)] = GOMOKU_WHITE
        val move = gomokuVcfWin(board, GOMOKU_WHITE)
        assertTrue("VCF 应找到强制取胜着", move != null)
        board[move!!] = GOMOKU_WHITE
        assertTrue("取该着后应形成活四（两个成五点）", gomokuCountImmediateWins(board, GOMOKU_WHITE) >= 2)
    }

    @Test
    fun vcf_nullWhenNoThreat() {
        val board = gomokuInitialBoard()
        board[gomokuIndex(7, 7)] = GOMOKU_WHITE
        board[gomokuIndex(7, 8)] = GOMOKU_BLACK
        assertEquals(null, gomokuVcfWin(board, GOMOKU_WHITE))
    }

    @Test
    fun vcf_nullWhenOpponentCanWinFirst() {
        val board = gomokuInitialBoard()
        for (c in 0 until 4) board[gomokuIndex(7, c)] = GOMOKU_BLACK
        board[gomokuIndex(5, 5)] = GOMOKU_WHITE
        board[gomokuIndex(5, 6)] = GOMOKU_WHITE
        board[gomokuIndex(5, 7)] = GOMOKU_WHITE
        assertEquals(null, gomokuVcfWin(board, GOMOKU_WHITE))
    }

    @Test
    fun vct_findsSoundForcedWinOnDoubleThree() {
        val board = gomokuInitialBoard()
        for ((r, c) in listOf(7 to 5, 7 to 6, 5 to 7, 6 to 7)) {
            board[gomokuIndex(r, c)] = GOMOKU_WHITE
        }
        val move = gomokuVctForcedWin(board, GOMOKU_WHITE)
        assertTrue("VCT 应找到双三杀", move != null)
        // 核验无假杀：走该着后，对黑方**全部**应手，白方都仍能一步杀
        board[move!!] = GOMOKU_WHITE
        for (i in 0 until GOMOKU_CELLS) {
            if (board[i] != GOMOKU_EMPTY) continue
            board[i] = GOMOKU_BLACK
            val blackWins = gomokuWinAt(board, i, GOMOKU_BLACK)
            val whiteStillWins = gomokuWinsInTwoMove(board, GOMOKU_WHITE) != null
            board[i] = GOMOKU_EMPTY
            assertTrue("黑方应手 $i 后白方仍应能杀", !blackWins && whiteStillWins)
        }
    }

    @Test
    fun vct_nullWhenNoThreat() {
        val board = gomokuInitialBoard()
        board[gomokuIndex(7, 7)] = GOMOKU_WHITE
        board[gomokuIndex(7, 8)] = GOMOKU_BLACK
        assertEquals(null, gomokuVctForcedWin(board, GOMOKU_WHITE))
    }

    @Test
    fun moveHeuristic_rewardsForkOverSingleOpenThree() {
        val board = gomokuInitialBoard()
        for ((r, c) in listOf(7 to 5, 7 to 6, 5 to 7, 6 to 7)) {
            board[gomokuIndex(r, c)] = GOMOKU_WHITE
        }
        val fork = gomokuIndex(7, 7)
        val side = gomokuIndex(7, 4)
        assertTrue(gomokuMoveHeuristic(board, fork, GOMOKU_WHITE) > gomokuMoveHeuristic(board, side, GOMOKU_WHITE))
    }

    @Test
    fun moveHeuristic_rewardsJumpFourFork() {
        // 跳四回归：落子 (7,7) 后横向 (7,5)(7,6)(7,7)_(7,9)、纵向 (5,7)(6,7)(7,7)_(9,7)
        // 均为 XXX_X 型跳四（沿轴连续子 cnt=3，成五点在空档 (7,8)/(8,7)）。
        // analyzeLine 的 cnt>=4 近似统计不到跳四，须由 fiveThreatsThrough 补探 → 双跳四应得叉杀加成。
        val board = gomokuInitialBoard()
        for ((r, c) in listOf(7 to 5, 7 to 6, 7 to 9, 5 to 7, 6 to 7, 9 to 7)) {
            board[gomokuIndex(r, c)] = GOMOKU_WHITE
        }
        val jumpFork = gomokuMoveHeuristic(board, gomokuIndex(7, 7), GOMOKU_WHITE)
        assertTrue("双跳四应获得 >=80000 的叉杀加成，实际:$jumpFork", jumpFork >= 80_000)

        // 对照：普通双活三（无跳四空档）不应触发叉杀加成
        val plain = gomokuInitialBoard()
        for ((r, c) in listOf(7 to 5, 7 to 6, 5 to 7, 6 to 7)) {
            plain[gomokuIndex(r, c)] = GOMOKU_WHITE
        }
        val plainFork = gomokuMoveHeuristic(plain, gomokuIndex(7, 7), GOMOKU_WHITE)
        assertTrue("普通双活三不应获得叉杀加成，实际:$plainFork", plainFork < 80_000)
    }

    @Test
    fun search_rootAlphaPassing_matchesPureMinimaxReference() {
        // 根节点 alpha 传递正确性：带传递的 gomokuChooseAiMove 必须与无剪枝纯 minimax
        // 参考实现（同候选/同深度/同评估/同赢棋分量纲）选出相同最优着（fail-soft 等价性）。
        val positions =
            listOf(
                // 局面 1：黑白缠斗的中局
                gomokuInitialBoard().apply {
                    for ((r, c) in listOf(7 to 7, 7 to 8, 6 to 7, 8 to 8)) this[gomokuIndex(r, c)] = GOMOKU_BLACK
                    for ((r, c) in listOf(6 to 6, 8 to 7, 7 to 6)) this[gomokuIndex(r, c)] = GOMOKU_WHITE
                },
                // 局面 2：更拥挤、含威胁的中局
                gomokuInitialBoard().apply {
                    for ((r, c) in listOf(7 to 5, 7 to 6, 6 to 6, 8 to 7, 9 to 7)) {
                        this[gomokuIndex(r, c)] = GOMOKU_BLACK
                    }
                    for ((r, c) in listOf(7 to 7, 6 to 5, 5 to 6, 8 to 8, 9 to 9, 10 to 7)) {
                        this[gomokuIndex(r, c)] = GOMOKU_WHITE
                    }
                },
            )
        for (board in positions) {
            for (difficulty in listOf(GomokuDifficulty.NORMAL, GomokuDifficulty.HARD)) {
                val expected = referenceChooseMove(board.copyOf(), difficulty)
                val actual = gomokuChooseAiMove(board.copyOf(), difficulty)
                assertEquals("根节点 alpha 传递改变了最优着（$difficulty）", expected, actual)
            }
        }
    }

    // ── 无剪枝纯 minimax 参考实现：复刻 gomokuMinimax 结构，仅去掉 alpha-beta 剪枝 ──
    private fun referenceMinimax(
        board: IntArray,
        depth: Int,
        turn: Int,
        topMoves: Int,
        radius: Int,
    ): Int {
        if (depth <= 0) return gomokuEvaluateBoard(board, GOMOKU_WHITE, radius)
        val moves = gomokuRankedMoves(board, turn, topMoves, radius)
        if (moves.isEmpty()) return gomokuEvaluateBoard(board, GOMOKU_WHITE, radius)
        var best = if (turn == GOMOKU_WHITE) Int.MIN_VALUE / 4 else Int.MAX_VALUE / 4
        for (move in moves) {
            board[move] = turn
            val score =
                if (gomokuWinAt(board, move, turn)) {
                    board[move] = GOMOKU_EMPTY
                    val win = GOMOKU_WIN_BASE + depth * GOMOKU_WIN_DEPTH_STEP
                    if (turn == GOMOKU_WHITE) win else -win
                } else {
                    val s = referenceMinimax(board, depth - 1, gomokuOpponent(turn), topMoves, radius)
                    board[move] = GOMOKU_EMPTY
                    s
                }
            best = if (turn == GOMOKU_WHITE) maxOf(best, score) else minOf(best, score)
        }
        return best
    }

    /** 复刻 gomokuChooseAiMove 的搜索路径（非 VCF 档位），但根节点全窗 + 内部无剪枝。 */
    private fun referenceChooseMove(
        board: IntArray,
        difficulty: GomokuDifficulty,
    ): Int? {
        gomokuFindImmediateWin(board, GOMOKU_WHITE)?.let { return it }
        gomokuFindImmediateWin(board, GOMOKU_BLACK)?.let { return it }
        val radius = difficulty.searchRadius
        val ranked = gomokuRankedMoves(board, GOMOKU_WHITE, difficulty.topMoves, radius)
        if (ranked.isEmpty()) return null
        var bestScore = Int.MIN_VALUE / 4
        var best = ranked.first()
        val work = board.copyOf()
        for (move in ranked) {
            work[move] = GOMOKU_WHITE
            if (gomokuWinAt(work, move, GOMOKU_WHITE)) {
                work[move] = GOMOKU_EMPTY
                return move
            }
            val score = referenceMinimax(work, difficulty.searchDepth - 1, GOMOKU_BLACK, difficulty.topMoves, radius)
            work[move] = GOMOKU_EMPTY
            if (score > bestScore) {
                bestScore = score
                best = move
            }
        }
        return best
    }

    @Test
    fun expert_blocksOpponentDoubleThreeFork() {
        val board = gomokuInitialBoard()
        for ((r, c) in listOf(7 to 5, 7 to 6, 5 to 7, 6 to 7)) {
            board[gomokuIndex(r, c)] = GOMOKU_BLACK
        }
        board[gomokuIndex(0, 0)] = GOMOKU_WHITE
        val fork = gomokuVctForcedWin(board, GOMOKU_BLACK)
        assertTrue("黑方应有双三叉杀点", fork != null)
        val move = gomokuChooseAiMove(board, GomokuDifficulty.EXPERT)
        board[move!!] = GOMOKU_WHITE
        assertEquals("白应堵住叉杀，堵后黑不应再有 VCT", null, gomokuVctForcedWin(board, GOMOKU_BLACK))
    }

    private fun playGomoku(
        whiteMove: (IntArray) -> Int?,
        blackMove: (IntArray) -> Int?,
    ): GomokuOutcome {
        val board = gomokuInitialBoard()
        var turn = GOMOKU_BLACK
        var guard = 0
        while (guard++ < GOMOKU_CELLS) {
            val move = (if (turn == GOMOKU_WHITE) whiteMove(board) else blackMove(board)) ?: break
            board[move] = turn
            if (gomokuWinAt(board, move, turn)) {
                return if (turn == GOMOKU_BLACK) GomokuOutcome.BLACK_WIN else GomokuOutcome.WHITE_WIN
            }
            if (gomokuIsFull(board)) return GomokuOutcome.DRAW
            turn = gomokuOpponent(turn)
        }
        return GomokuOutcome.DRAW
    }
}

package com.xiaoxiong.weather.ui.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PlaneGame] 运行时单测：状态机、自动开火、武器升降、炸弹、Boss 阶段、胜负、
 * 事件消费、暂停与确定性。
 */
class PlaneGameTest {
    private fun newGame(difficulty: PlaneDifficulty = PlaneDifficulty.STANDARD): PlaneGame =
        PlaneGame().apply {
            resize(600f, 1080f)
            this.difficulty = difficulty
        }

    private fun enemyBulletAtPlayer(
        game: PlaneGame,
        id: Int,
    ): PlaneBullet =
        PlaneBullet(
            id = id,
            owner = PlaneBulletOwner.ENEMY,
            shape = PlaneBulletShape.CIRCLE,
            x = game.player.x,
            y = game.player.y,
            vx = 0f,
            vy = 0f,
            damage = 1,
            radius = PlaneConfig.ENEMY_BULLET_RADIUS,
        )

    private fun playerBulletAt(
        id: Int,
        x: Float,
        y: Float,
        damage: Int,
    ): PlaneBullet =
        PlaneBullet(
            id = id,
            owner = PlaneBulletOwner.PLAYER,
            shape = PlaneBulletShape.CIRCLE,
            x = x,
            y = y,
            vx = 0f,
            vy = 0f,
            damage = damage,
            radius = PlaneConfig.PLAYER_BULLET_RADIUS,
        )

    // ---------------------------------------------------------------------
    // 开局 / 基础
    // ---------------------------------------------------------------------

    @Test
    fun startGame_initialState() {
        val game = newGame()
        game.startGame(seed = 1L)
        assertEquals(PlanePhase.PLAYING, game.phase)
        assertEquals(PlaneConfig.START_LIVES, game.startLives)
        assertEquals(PlaneConfig.START_LIVES, game.player.lives)
        assertEquals(PlaneConfig.START_BOMBS, game.player.bombs)
        assertEquals(PlaneConfig.MIN_WEAPON_LEVEL, game.player.weaponLevel)
        assertEquals(180f, game.fieldH, 0.01f)
        assertEquals(0, game.waveIndex)
        assertEquals(PlaneConfig.WAVE_INTRO_TICKS, game.betweenWaveTicks)
        assertTrue(game.player.alive)
    }

    @Test
    fun startGame_usesConfiguredStartLives_andClamps() {
        val game = newGame()
        game.startLives = 7
        game.startGame(seed = 101L)
        assertEquals(7, game.player.lives)

        game.startLives = 99
        assertEquals("设置值应夹到上限", PlaneConfig.START_LIVES_MAX, game.startLives)
        game.startGame(seed = 102L)
        assertEquals(PlaneConfig.START_LIVES_MAX, game.player.lives)

        game.startLives = -3
        assertEquals("设置值应夹到下限", PlaneConfig.START_LIVES_MIN, game.startLives)
        game.startGame(seed = 103L)
        assertEquals(PlaneConfig.START_LIVES_MIN, game.player.lives)
    }

    @Test
    fun startLivesOne_settlesOnFirstHit_withoutShieldLeak() {
        val game = newGame()
        game.startLives = 1
        game.startGame(seed = 104L)
        assertEquals(1, game.player.lives)
        game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        game.enemies.clear()
        game.enemyBullets.clear()
        game.enemyBullets += enemyBulletAtPlayer(game, 995)
        game.advanceTicks(1)
        assertEquals(0, game.player.lives)
        assertFalse(game.player.alive)
        assertEquals("命数 0 必须立即结算", PlanePhase.SETTLED, game.phase)
    }

    @Test
    fun startLivesMax_keepsFullHealthPool() {
        val game = newGame()
        val lives = PlaneConfig.START_LIVES_MAX
        game.startLives = lives
        game.startGame(seed = 105L)
        assertEquals(lives, game.player.lives)
        game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        // 抽查：承受若干次受击后命数按次递减，仍存活
        val hits = 5
        repeat(hits) { index ->
            game.enemies.clear()
            game.enemyBullets.clear()
            game.enemyBullets += enemyBulletAtPlayer(game, 1000 + index)
            game.advanceTicks(1)
            game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        }
        assertEquals("开局 $lives 条命受击 $hits 次后应剩余", lives - hits, game.player.lives)
        assertTrue(game.player.alive)
        assertEquals(PlanePhase.PLAYING, game.phase)
    }

    @Test
    fun startGame_clearsPreviousEventFlags() {
        val game = newGame()
        game.pendingHapticLose = true
        game.pendingHapticBossDown = true
        game.startGame(seed = 2L)
        assertFalse(game.pendingHapticLose)
        assertFalse(game.pendingHapticBossDown)
    }

    @Test
    fun autoFire_spawnsLevelOneBullet() {
        val game = newGame()
        game.startGame(seed = 3L)
        game.advanceTicks(1)
        assertEquals(1, game.playerBullets.size)
        assertTrue(game.pendingHapticShot)
        assertEquals(PlaneBulletShape.CIRCLE, game.playerBullets[0].shape)
    }

    @Test
    fun sameSeed_sameTicks_produceIdenticalState() {
        val a = newGame()
        val b = newGame()
        a.startGame(seed = 42L)
        b.startGame(seed = 42L)
        a.advanceTicks(1200)
        b.advanceTicks(1200)
        assertEquals(a.phase, b.phase)
        assertEquals(a.score, b.score)
        assertEquals(a.kills, b.kills)
        assertEquals(a.waveIndex, b.waveIndex)
        assertEquals(a.enemies.size, b.enemies.size)
        a.enemies.zip(b.enemies).forEach { (left, right) ->
            assertEquals(left.id, right.id)
            assertEquals(left.x, right.x, 0f)
            assertEquals(left.y, right.y, 0f)
            assertEquals(left.hp, right.hp)
        }
        assertEquals(a.player.x, b.player.x, 0f)
        assertEquals(a.player.y, b.player.y, 0f)
    }

    // ---------------------------------------------------------------------
    // 武器 / 道具
    // ---------------------------------------------------------------------

    @Test
    fun weaponPowerUp_upgradesToMax_thenStays() {
        val game = newGame()
        game.startGame(seed = 4L)
        repeat(6) { index ->
            game.powerUps +=
                PlanePowerUp(
                    id = 100 + index,
                    kind = PlanePowerUpKind.WEAPON,
                    x = game.player.x,
                    y = game.player.y,
                    vy = 0f,
                )
            game.advanceTicks(1)
        }
        assertEquals(PlaneConfig.MAX_WEAPON_LEVEL, game.player.weaponLevel)
        assertTrue("满级后再吃 P 应进入过载", game.player.overdriveTicks > 0)
        assertTrue(game.pendingHapticPowerup)
        assertTrue(game.score >= 6 * PlaneConfig.POWERUP_SCORE)
    }

    @Test
    fun shieldAndLifePowerUps_apply() {
        val game = newGame()
        game.startGame(seed = 41L)
        game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 1)
        val livesBefore = game.player.lives
        game.powerUps +=
            PlanePowerUp(
                id = 501,
                kind = PlanePowerUpKind.SHIELD,
                x = game.player.x,
                y = game.player.y,
                vy = 0f,
            )
        game.advanceTicks(1)
        assertTrue(game.player.invulnTicks >= PlaneConfig.SHIELD_INVULN_TICKS - 1)
        game.powerUps +=
            PlanePowerUp(
                id = 502,
                kind = PlanePowerUpKind.LIFE,
                x = game.player.x,
                y = game.player.y,
                vy = 0f,
            )
        game.advanceTicks(1)
        assertEquals(livesBefore + 1, game.player.lives)
    }

    @Test
    fun bossSpawn_assignsRotatingKind() {
        // 第 10 波起偶数轮 Boss 波已是 BOSS2 空中母舰（不读 kind）；主力舰 kind 轮换用第 25 波验证：
        // bossKindForWave(25) → cycle=(25/5−1)%3=1 → RINGMASTER
        val game = newGame()
        game.startGame(seed = 42L, startWave = PLANE_BOSS_EVERY * 5)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS + 2)
        val boss = game.enemies.firstOrNull { it.isBoss }
        assertTrue(boss != null)
        assertEquals(PlaneEnemyType.BOSS, boss!!.type)
        assertEquals(PlaneBossKind.RINGMASTER, boss.bossKind)
    }

    @Test
    fun boss2Spawn_onEvenBossRound() {
        val game = newGame()
        game.startGame(seed = 43L, startWave = PLANE_BOSS_EVERY * 2)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS + 2)
        val boss = game.enemies.firstOrNull { it.isBoss }
        assertNotNull("第 10 波（偶数轮）Boss 应出场", boss)
        assertEquals("第 10 波（偶数轮）应为空中母舰", PlaneEnemyType.BOSS2, boss!!.type)
        assertTrue(game.bossActive)
        assertEquals("母舰形态固定，不读 kind", PlaneBossKind.STANDARD, boss.bossKind)
    }

    @Test
    fun playerHit_dropsWeaponLevel_andBlocksWhileInvulnerable() {
        val game = newGame()
        game.startGame(seed = 5L)
        game.player.weaponLevel = 3
        // 初始无敌耗尽
        game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        game.enemyBullets += enemyBulletAtPlayer(game, 900)
        game.advanceTicks(1)
        assertEquals(2, game.player.lives)
        assertEquals(2, game.player.weaponLevel)
        assertTrue(game.pendingHapticPlayerHit)
        assertTrue(game.player.invulnTicks > 0)

        // 无敌期内再命中：不掉命，且子弹不被吞掉（穿过 / 可擦弹）
        game.clearEventFlags()
        game.enemyBullets += enemyBulletAtPlayer(game, 901)
        game.advanceTicks(1)
        assertEquals(2, game.player.lives)
        assertFalse(game.pendingHapticPlayerHit)
        assertTrue("无敌期内子弹应保留而不是被无声删除", game.enemyBullets.any { it.id == 901 })
    }

    @Test
    fun enemyBullet_overlappingPlayer_afterInvulnExpires_dealsDamage() {
        val game = newGame()
        game.startGame(seed = 51L)
        game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        game.enemyBullets += enemyBulletAtPlayer(game, 960)
        game.advanceTicks(1)
        assertEquals(2, game.player.lives)

        // 清掉场上干扰，留下一颗与玩家重叠的静止弹等待无敌结束
        game.enemies.clear()
        game.enemyBullets.clear()
        game.enemyBullets += enemyBulletAtPlayer(game, 961)
        val invuln = game.difficulty.hitInvulnTicks
        game.advanceTicks(invuln - 1)
        assertEquals("无敌结束前不掉命", 2, game.player.lives)
        assertTrue(game.enemyBullets.any { it.id == 961 })

        game.advanceTicks(1)
        assertEquals("无敌结束同一颗弹应立即结算", 1, game.player.lives)
        assertFalse("结算后被移除", game.enemyBullets.any { it.id == 961 })
    }

    @Test
    fun turretFire_includesRectBarBullet() {
        val game = newGame()
        game.startGame(seed = 52L)
        game.advanceTicks(1)
        game.enemies.clear()
        game.enemies +=
            PlaneEnemy(
                id = 970,
                type = PlaneEnemyType.TURRET,
                x = 50f,
                y = 32f,
                vx = 0f,
                vy = 0f,
                hp = 8,
                maxHp = 8,
                fireTimerTicks = 0,
                targetY = 32f,
            )
        game.advanceTicks(1)
        assertTrue("炮台开火应生成 RECT 长条弹", game.enemyBullets.any { it.shape == PlaneBulletShape.RECT })
        val bar = game.enemyBullets.first { it.shape == PlaneBulletShape.RECT }
        assertTrue("长条弹向下压", bar.vy > 0f)
        assertFalse("炮台长条弹不应带 Boss 标记（避免品红配色）", bar.boss)
        assertEquals(PlaneConfig.TURRET_BAR_HALF_WIDTH, bar.radius, 1e-4f)
        assertEquals(PlaneConfig.TURRET_BAR_HALF_HEIGHT, bar.halfLength, 1e-4f)
    }

    @Test
    fun heliAndTank_fireTheirOwnBulletPatterns() {
        val game = newGame()
        game.startGame(seed = 53L)
        game.advanceTicks(1)
        game.enemies.clear()
        game.enemyBullets.clear()
        game.enemies +=
            PlaneEnemy(
                id = 975,
                type = PlaneEnemyType.HELI,
                x = 50f,
                y = PlaneLogic.HELI_HOVER_Y,
                vx = 0f,
                vy = 0f,
                hp = 6,
                maxHp = 6,
                fireTimerTicks = 0,
            )
        game.enemies +=
            PlaneEnemy(
                id = 976,
                type = PlaneEnemyType.TANK,
                x = 50f,
                y = game.fieldH - PlaneLogic.TANK_GROUND_MARGIN,
                vx = 12f,
                vy = 0f,
                hp = 9,
                maxHp = 9,
                fireTimerTicks = 0,
            )
        game.advanceTicks(1)
        assertEquals("直升机 3 发向下扇形 + 装甲车 1 发瞄准炮弹", 4, game.enemyBullets.count { it.shape == PlaneBulletShape.CIRCLE })
        assertTrue(
            "直升机向下扇形至少有 3 发朝下",
            game.enemyBullets.count { it.shape == PlaneBulletShape.CIRCLE && it.vy > 0f } >= 3,
        )
        assertTrue("装甲车应发射竖直向上的 CAPSULE 跟踪弹", game.enemyBullets.any { it.shape == PlaneBulletShape.CAPSULE && it.vx == 0f && it.vy < 0f })
    }

    @Test
    fun bomb_clearsBullets_andDamagesAllEnemies() {
        val game = newGame()
        game.startGame(seed = 6L)
        game.advanceTicks(1)
        game.enemies +=
            PlaneEnemy(
                id = 500,
                type = PlaneEnemyType.GRUNT,
                x = 20f,
                y = 40f,
                vx = 0f,
                vy = 0f,
                hp = 3,
                maxHp = 3,
                fireTimerTicks = 999,
            )
        game.enemies +=
            PlaneEnemy(
                id = 501,
                type = PlaneEnemyType.WEAVER,
                x = 80f,
                y = 40f,
                vx = 0f,
                vy = 0f,
                hp = 5,
                maxHp = 5,
                fireTimerTicks = 999,
            )
        game.enemyBullets +=
            PlaneBullet(
                id = 600,
                owner = PlaneBulletOwner.ENEMY,
                shape = PlaneBulletShape.CIRCLE,
                x = 10f,
                y = 100f,
                vx = 0f,
                vy = 0f,
                damage = 1,
                radius = PlaneConfig.ENEMY_BULLET_RADIUS,
            )
        assertTrue(game.useBomb())
        assertEquals(1, game.player.bombs)
        assertTrue(game.enemyBullets.isEmpty())
        assertTrue("炸弹应击毁两个小怪", game.kills >= 2)
        assertTrue(game.pendingHapticBomb)
        assertTrue(game.player.invulnTicks >= PlaneConfig.BOMB_INVULN_TICKS)

        game.player.bombs = 0
        assertFalse("无炸弹时使用应失败", game.useBomb())
    }

    // ---------------------------------------------------------------------
    // 擦弹
    // ---------------------------------------------------------------------

    @Test
    fun graze_awardsOncePerBullet() {
        val game = newGame()
        game.startGame(seed = 7L)
        val before = game.score
        game.enemyBullets +=
            PlaneBullet(
                id = 700,
                owner = PlaneBulletOwner.ENEMY,
                shape = PlaneBulletShape.CIRCLE,
                x = game.player.x + 3.5f,
                y = game.player.y,
                vx = 0f,
                vy = 0f,
                damage = 1,
                radius = PlaneConfig.ENEMY_BULLET_RADIUS,
            )
        game.advanceTicks(1)
        assertEquals(1, game.grazeCount)
        assertEquals(before + PlaneConfig.GRAZE_SCORE, game.score)
        assertTrue(game.pendingHapticGraze)
        game.advanceTicks(1)
        assertEquals("同一颗子弹只擦一次", 1, game.grazeCount)
    }

    // ---------------------------------------------------------------------
    // 波次 / Boss / 胜负
    // ---------------------------------------------------------------------

    @Test
    fun bossWave_warns_thenSpawnsBoss() {
        val game = newGame()
        game.startGame(seed = 8L, startWave = 5)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS)
        assertEquals(5, game.waveIndex)
        assertTrue(game.bossWarningTicks > 0)
        assertTrue(game.pendingHapticBossWarning)
        assertTrue(game.enemies.none { it.isBoss })

        game.advanceTicks(PlaneConfig.BOSS_WARNING_TICKS)
        val boss = game.enemies.firstOrNull { it.isBoss }
        assertNotNull("Boss 应在警告结束后出现", boss)
        assertTrue(game.bossActive)
    }

    @Test
    fun boss_sweepCoversBothSidesOfSpawnWithinAmplitude() {
        val game = newGame()
        game.startGame(seed = 106L, startWave = PLANE_BOSS_EVERY)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS)
        val boss = game.enemies.first { it.isBoss }
        val spawnX = boss.x
        var minX = boss.x
        var maxX = boss.x
        repeat(60 * 20) {
            // 压住玩家火力，避免 20 秒内把 Boss 打死导致采样停止
            game.player.fireCooldownTicks = 99999
            game.player.invulnTicks = 99999
            game.enemyBullets.clear()
            game.advanceTicks(1)
            minX = minOf(minX, boss.x)
            maxX = maxOf(maxX, boss.x)
        }
        val amplitude = PlaneLogic.BOSS_SWEEP_SPEED / PlaneLogic.BOSS_SWEEP_OMEGA
        assertTrue("Boss 必须扫到出生点左侧（minX=$minX spawn=$spawnX）", minX < spawnX - 10f)
        assertTrue("Boss 扫射幅度应受速度约束（maxX=$maxX）", maxX <= spawnX + amplitude + 1f)
    }

    @Test
    fun bossPhaseTransition_clearsBullets() {
        val game = newGame()
        game.startGame(seed = 9L, startWave = 5)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS)
        game.advanceTicks(120)
        val boss = game.enemies.first { it.isBoss }
        val damageToPhaseOne = boss.maxHp / 2 + 1
        game.enemyBullets += enemyBulletAtPlayer(game, 910)
        game.playerBullets += playerBulletAt(911, boss.x, boss.y, damage = damageToPhaseOne)
        game.advanceTicks(1)
        assertEquals(1, boss.bossPhase)
        assertTrue("阶段切换应清空敌弹", game.enemyBullets.isEmpty())

        game.enemyBullets += enemyBulletAtPlayer(game, 912)
        game.playerBullets += playerBulletAt(913, boss.x, boss.y, damage = 40)
        game.advanceTicks(1)
        assertEquals(2, boss.bossPhase)
        assertTrue("第二次阶段切换同样清弹", game.enemyBullets.isEmpty())
    }

    @Test
    fun boss2PhaseTransition_clearsBulletsAndPausesFire() {
        val game = newGame()
        game.startGame(seed = 62L, startWave = PLANE_BOSS_EVERY * 2)
        // 压住玩家火力与受击，专注阶段切换行为
        game.player.fireCooldownTicks = 99999
        game.player.invulnTicks = 99999
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS)
        game.advanceTicks(150)
        val boss = game.enemies.first { it.isBoss }
        assertEquals(PlaneEnemyType.BOSS2, boss.type)
        assertTrue("母舰应已开火攒弹", game.enemyBullets.isNotEmpty())

        // 打到 2/3 阈值以下进入阶段 1（按当前 hp 动态计算，容忍残余 chip 伤害）
        val damage = boss.hp - boss.maxHp / 2
        game.playerBullets += playerBulletAt(921, boss.x, boss.y, damage = damage)
        game.advanceTicks(1)
        assertEquals(1, boss.bossPhase)
        assertTrue("阶段切换应清空敌弹", game.enemyBullets.isEmpty())
        assertTrue("阶段切换应停顿（开火计时重置）", boss.fireTimerTicks > 0)

        game.advanceTicks(28)
        assertTrue("停顿 30 tick 内不得开火", game.enemyBullets.isEmpty())
        game.advanceTicks(4)
        assertTrue("停顿结束后恢复开火", game.enemyBullets.isNotEmpty())
    }

    @Test
    fun defeatingBoss_continuesEndlessly_withoutWinEvent() {
        // 奇数轮 Boss 波（第 5 波）：主力舰 BOSS
        val game = newGame()
        game.startGame(seed = 10L, startWave = PLANE_BOSS_EVERY)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS)
        game.advanceTicks(120)
        val boss = game.enemies.first { it.isBoss }
        assertEquals(PlaneEnemyType.BOSS, boss.type)
        game.playerBullets += playerBulletAt(920, boss.x, boss.y, damage = 99999)
        game.advanceTicks(1)
        assertTrue(game.enemies.isEmpty())
        assertTrue(game.pendingHapticBossDown)
        assertFalse("Boss 死亡只触发 bossDown，不应再叠加 explosion 音", game.pendingHapticExplosion)
        game.advanceTicks(1)
        assertEquals("无尽模式：击破 Boss 不结算", PlanePhase.PLAYING, game.phase)
        assertFalse("无尽模式不再触发 WIN 事件", game.pendingHapticWin)
        assertFalse(game.pendingHapticLose)
        assertTrue(game.player.alive)
        // 波次间隔后继续进入下一波非 Boss 编队
        game.advanceTicks(PlaneConfig.WAVE_GAP_TICKS)
        assertEquals(PLANE_BOSS_EVERY + 1, game.waveIndex)
        assertEquals(PlanePhase.PLAYING, game.phase)
    }

    @Test
    fun defeatingBoss2_continuesEndlessly_withoutWinEvent() {
        // 偶数轮 Boss 波（第 10 波）：空中母舰 BOSS2，击破后同样继续无尽
        val game = newGame()
        game.startGame(seed = 61L, startWave = PLANE_BOSS_EVERY * 2)
        game.advanceTicks(PlaneConfig.WAVE_INTRO_TICKS + PlaneConfig.BOSS_WARNING_TICKS)
        game.advanceTicks(120)
        val boss = game.enemies.first { it.isBoss }
        assertEquals(PlaneEnemyType.BOSS2, boss.type)
        game.playerBullets += playerBulletAt(920, boss.x, boss.y, damage = 99999)
        game.advanceTicks(1)
        assertTrue(game.enemies.isEmpty())
        assertTrue(game.pendingHapticBossDown)
        assertFalse("Boss 死亡只触发 bossDown，不应再叠加 explosion 音", game.pendingHapticExplosion)
        // 清掉残余弹幕并压住受击，专注「继续无尽」断言
        game.enemyBullets.clear()
        game.player.invulnTicks = 99999
        game.advanceTicks(1)
        assertEquals("无尽模式：击破 BOSS2 不结算", PlanePhase.PLAYING, game.phase)
        assertFalse("无尽模式不再触发 WIN 事件", game.pendingHapticWin)
        assertFalse(game.pendingHapticLose)
        assertTrue(game.player.alive)
        game.advanceTicks(PlaneConfig.WAVE_GAP_TICKS)
        assertEquals(PLANE_BOSS_EVERY * 2 + 1, game.waveIndex)
        assertEquals(PlanePhase.PLAYING, game.phase)
    }

    @Test
    fun enemyBulletCap_evictsOldest_andKeepsNewShots() {
        val game = newGame()
        game.startGame(seed = 60L)
        game.advanceTicks(1)
        game.enemies.clear()
        game.enemyBullets.clear()
        // 灌满硬上限：静止弹悬在场上方（远离玩家，不触发擦弹 / 命中），id 连续便于断言挤出顺序
        repeat(PlaneConfig.MAX_ENEMY_BULLETS) { i ->
            game.enemyBullets +=
                PlaneBullet(
                    id = 5000 + i,
                    owner = PlaneBulletOwner.ENEMY,
                    shape = PlaneBulletShape.CIRCLE,
                    x = 50f,
                    y = 20f,
                    vx = 0f,
                    vy = 0f,
                    damage = 1,
                    radius = PlaneConfig.ENEMY_BULLET_RADIUS,
                )
        }
        // 一架直升机在悬停高度开火（3 发向下扇形）
        game.enemies +=
            PlaneEnemy(
                id = 977,
                type = PlaneEnemyType.HELI,
                x = 50f,
                y = PlaneLogic.HELI_HOVER_Y,
                vx = 0f,
                vy = 0f,
                hp = 6,
                maxHp = 6,
                fireTimerTicks = 0,
            )
        game.advanceTicks(1)
        assertEquals("灌满后继续开火不得超过硬上限", PlaneConfig.MAX_ENEMY_BULLETS, game.enemyBullets.size)
        assertFalse("最旧弹应被挤出（5000）", game.enemyBullets.any { it.id == 5000 })
        assertFalse("最旧弹应被挤出（5001）", game.enemyBullets.any { it.id == 5001 })
        assertFalse("最旧弹应被挤出（5002）", game.enemyBullets.any { it.id == 5002 })
        assertEquals("列表头部是第 4 旧的弹", 5003, game.enemyBullets.first().id)
        assertEquals("3 发新弹（有速度）都在场", 3, game.enemyBullets.count { it.vx != 0f || it.vy != 0f })
    }

    @Test
    fun losingAllLives_settlesDefeat() {
        val game = newGame()
        game.startGame(seed = 11L)
        game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        repeat(3) { index ->
            game.enemies.clear()
            game.enemyBullets.clear()
            game.enemyBullets += enemyBulletAtPlayer(game, 930 + index)
            game.advanceTicks(1)
            if (index < 2) game.advanceTicks(PlaneConfig.HIT_INVULN_TICKS + 2)
        }
        assertEquals(0, game.player.lives)
        assertFalse(game.player.alive)
        assertEquals(PlanePhase.SETTLED, game.phase)
        assertTrue(game.pendingHapticLose)
        assertFalse(game.pendingHapticWin)
    }

    // ---------------------------------------------------------------------
    // 事件去重 / 掉落 / 暂停 / 天气
    // ---------------------------------------------------------------------

    @Test
    fun events_areDeduplicatedWithinTick_andConsumedOnce() {
        val game = newGame()
        game.startGame(seed = 12L)
        game.advanceTicks(1)
        game.enemies +=
            PlaneEnemy(
                id = 800,
                type = PlaneEnemyType.GRUNT,
                x = 20f,
                y = 30f,
                vx = 0f,
                vy = 0f,
                hp = 1,
                maxHp = 1,
                fireTimerTicks = 999,
            )
        game.enemies +=
            PlaneEnemy(
                id = 801,
                type = PlaneEnemyType.GRUNT,
                x = 80f,
                y = 30f,
                vx = 0f,
                vy = 0f,
                hp = 1,
                maxHp = 1,
                fireTimerTicks = 999,
            )
        game.playerBullets += playerBulletAt(810, 20f, 30f, damage = 5)
        game.playerBullets += playerBulletAt(811, 80f, 30f, damage = 5)
        game.advanceTicks(1)
        val events = game.consumeEvents()
        assertTrue(events.explosion)
        assertFalse("消费后标志应复位", game.pendingHapticExplosion)
        assertFalse("同一 tick 的重复触发只算一次", game.consumeEvents().explosion)
    }

    @Test
    fun transportKill_dropsPowerUpGuaranteed() {
        val game = newGame()
        game.startGame(seed = 13L)
        game.advanceTicks(1)
        game.enemies +=
            PlaneEnemy(
                id = 820,
                type = PlaneEnemyType.TRANSPORT,
                x = 50f,
                y = 60f,
                vx = 0f,
                vy = 0f,
                hp = 1,
                maxHp = 1,
                fireTimerTicks = 999,
            )
        game.playerBullets += playerBulletAt(821, 50f, 60f, damage = 5)
        game.advanceTicks(1)
        assertEquals(1, game.kills)
        assertTrue("运输机击毁必掉道具", game.powerUps.isNotEmpty())
    }

    @Test
    fun pause_blocksTick_untilResume() {
        val game = newGame()
        game.startGame(seed = 14L)
        game.advanceTicks(10)
        val ticks = game.tickCount
        game.pause()
        assertEquals(PlanePhase.PAUSED, game.phase)
        game.tick(0.5f)
        assertEquals(ticks, game.tickCount)
        game.resume()
        game.tick(1f / 60f)
        assertEquals(ticks + 1, game.tickCount)
    }

    @Test
    fun dpadAxis_movesAtCappedSpeed_andClampsBounds() {
        val game = newGame()
        game.startGame(seed = 21L)
        val startX = game.player.x
        val startY = game.player.y
        game.setMoveAxis(1f, 0f)
        game.advanceTicks(15)
        val expected = PlaneConfig.DPAD_SPEED * PlaneConfig.LOGIC_STEP_SECONDS * 15f
        assertEquals(startX + expected, game.player.x, 0.02f)
        assertEquals(startY, game.player.y, 0.02f)

        game.setMoveAxis(-1f, 0f)
        game.advanceTicks(600)
        assertEquals(PlaneConfig.PLAYER_RADIUS, game.player.x, 0.02f)

        game.setMoveAxis(Float.NaN, 1f)
        assertEquals(-1f, game.moveAxisX, 0f)
        assertEquals(0f, game.moveAxisY, 0f)
    }

    @Test
    fun pause_clearsMoveAxis_soResumeDoesNotKeepSliding() {
        val game = newGame()
        game.startGame(seed = 22L)
        game.setMoveAxis(1f, 1f)
        game.pause()
        assertEquals(0f, game.moveAxisX, 0f)
        assertEquals(0f, game.moveAxisY, 0f)
        val x = game.player.x
        val y = game.player.y
        game.resume()
        game.advanceTicks(12)
        assertEquals(x, game.player.x, 0.02f)
        assertEquals(y, game.player.y, 0.02f)
    }

    @Test
    fun startGame_clearsMoveAxis() {
        val game = newGame()
        game.startGame(seed = 23L)
        game.setMoveAxis(0f, -1f)
        game.startGame(seed = 24L)
        assertEquals(0f, game.moveAxisX, 0f)
        assertEquals(0f, game.moveAxisY, 0f)
    }

    @Test
    fun snowWeather_slowsEnemyMotion() {
        val game = newGame()
        val enemy =
            PlaneEnemy(
                id = 1,
                type = PlaneEnemyType.GRUNT,
                x = 50f,
                y = 20f,
                vx = 0f,
                vy = 0f,
                hp = 3,
                maxHp = 3,
                fireTimerTicks = 0,
            )
        game.setWeather(71, true)
        assertEquals(FarmWeather.SNOWY, game.weather)
        val snowy =
            PlaneLogic
                .enemyVelocity(enemy, 50f, 180f, game.difficulty.enemySpeedMul * PlaneConfig.weatherSpeedMul(game.weather))
                .second
        game.setWeather(0, true)
        assertEquals(FarmWeather.SUNNY, game.weather)
        val sunny =
            PlaneLogic
                .enemyVelocity(enemy, 50f, 180f, game.difficulty.enemySpeedMul * PlaneConfig.weatherSpeedMul(game.weather))
                .second
        assertTrue("雪天敌人应稍慢", snowy < sunny)
    }
}

package com.piggyemul.n3ds

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.EditText
import android.widget.Toast
import com.piggyemul.n3ds.az.CiaActivity
import java.io.File

/**
 * 설정. extra가 없으면 카테고리 목록, "cat"이 있으면 그 카테고리의 항목.
 * "game"(게임 키)이 있으면 그 게임만의 값: 각 항목의 기본은 "공통 설정 따름".
 */
open class SettingsActivity : RowsActivity() {
    // 업데이트 설치 허용 화면에서 돌아옴
    override fun onResume() {
        super.onResume()
        Updater.afterAllow(this)
    }

    private var game: String? = null
    private var gameName: String? = null

    companion object {
        /** 카테고리: id, 이름, 설명, 게임별로도 있는지. 사용자가 자주 만지는 것부터. */
        val CATEGORIES = listOf(
            Triple("display", L.t("디스플레이"), L.t("해상도, 화면 배치, 오른쪽 눈, FPS 표시")) to true,
            Triple("audio", L.t("오디오"), L.t("음량, 소리 늘이기, 실시간 오디오")) to true,
            Triple("gamepad", L.t("게임패드"), L.t("버튼 배치, 스틱 데드존, 가상 패드, 단축키")) to true,
            Triple("graphics", L.t("그래픽"), L.t("Vulkan/OpenGL, GPU 드라이버, 셰이더")) to true,
            Triple("textures", L.t("텍스처"), L.t("텍스처 교체(텍스처 팩), 텍스처 덤프")) to true,
            Triple("system", L.t("시스템"), L.t("앱 언어, New 3DS 모드, 지역, 언어, 사용자 이름")) to true,
            Triple("performance", L.t("성능"), L.t("게임 속도, CPU 클럭")) to true,
            Triple("mode", L.t("실행 모드"), L.t("새 게임의 기본 실행 모드, 화면 방향")) to false,
            Triple("files", L.t("파일"), L.t("롬 폴더, CIA 설치, 콘솔 키")) to false,
            Triple("about", L.t("업데이트·정보"), L.t("업데이트 확인, 버전")) to false,
        )

        fun open(context: Context, category: String? = null, game: String? = null, gameName: String? = null) {
            // 게임 중 메뉴(:az 프로세스)에서 열면 같은 프로세스의 화면으로
            val cls = if (context.javaClass.name.contains(".az.")) com.piggyemul.n3ds.az.AzSettingsActivity::class.java else SettingsActivity::class.java
            context.startActivity(Intent(context, cls)
                .putExtra("cat", category).putExtra("game", game).putExtra("gameName", gameName))
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Options.migrate(this)
        game = intent.getStringExtra("game")
        gameName = intent.getStringExtra("gameName")
        val cat = intent.getStringExtra("cat")
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        if (cat == null) {
            page(L.t("설정"), L.f("{0} {1} · 모든 게임에 적용", getString(R.string.app_name), version))
            for ((info, _) in CATEGORIES) category(info.second, info.third) { open(this, info.first) }
            return
        }
        val title = CATEGORIES.first { it.first.first == cat }.first.second
        page(title, if (game != null) L.f("{0} · 이 게임만", gameName) else L.t("모든 게임에 적용"))
        when (cat) {
            "display" -> {
                opt(Options.RESOLUTION)
                // 화면 배치: 화면이 둘인 기기는 안내 그림만, 하나인 기기는 방향과 배치(그림으로 미리보기)
                if (LayoutPreview.dualScreen(this)) {
                    section(L.t("화면 배치"))
                    note(L.t("이 기기는 화면이 둘이에요. 3DS 위 화면은 상단 화면(메인)에, 아래 화면은 하단 화면(서브)에 나오고, 하단 화면은 터치로 써요."))
                    preview(LayoutPreview.Kind.DUAL, null)
                } else {
                    section(L.t("화면 배치"))
                    val orientations = listOf("auto" to L.t("자동"), "landscape" to L.t("가로"), "portrait" to L.t("세로"))
                    if (game == null) {
                        row(L.t("기기 방향"), L.t("게임할 때 기기를 어떻게 들지 골라요."), { orientations.first { it.first == Library.orientation(this) }.second }) {
                            val i = orientations.indexOfFirst { it.first == Library.orientation(this) }
                            Library.prefs(this).edit().putString("orientation", orientations[(i + 1) % orientations.size].first).apply()
                        }
                    }
                    opt(Options.LAYOUT)
                    preview(LayoutPreview.Kind.LANDSCAPE, Options.LAYOUT)
                    opt(Options.PORTRAIT_LAYOUT)
                    preview(LayoutPreview.Kind.PORTRAIT, Options.PORTRAIT_LAYOUT)
                    section(L.t("기타"))
                }
                opt(Options.RIGHT_EYE)
                opt(Options.FILTER)
                opt(Options.TEXTURE_FILTER)
                opt(Options.VSYNC)
                opt(Options.SHOW_FPS)
                note(L.t("프레임 제한은 성능 › 게임 속도 제한(100% = 60fps)으로 정해요."))
            }
            "audio" -> {
                opt(Options.VOLUME)
                opt(Options.STRETCH)
                opt(Options.REALTIME)
                note(L.t("리컴파일 실행의 저지연 사운드·소리 타이밍은 게임 중 메뉴(뒤로가기, FN 또는 L3+R2) › 설정 › 바로 적용에 있어요."))
            }
            "gamepad" -> {
                section(L.t("버튼 (일반·리컴파일 같이 적용)"))
                row(if (game == null) L.t("버튼 맵핑") else L.t("이 게임 버튼 맵핑"), L.t("3DS 버튼마다 기기 버튼·스틱 방향을 정해요.")) {
                    com.piggyemul.n3ds.input.ButtonMapActivity.open(this, "map", game, gameName)
                }
                if (game == null) row(L.t("단축키"), L.t("메뉴, 끝내기, 화면 바꾸기, 배속, 상태 저장 등")) {
                    com.piggyemul.n3ds.input.ButtonMapActivity.open(this, "shortcuts")
                }
                opt(Options.DEAD_ZONE)
                section(L.t("가상 패드 (일반·리컴파일 같이 적용)"))
                padRows()
                row(if (game == null) L.t("버튼 배치 편집") else L.t("이 게임 버튼 배치 편집"),
                    L.t("버튼마다 위치·크기를 바꾸고, 여러 개를 골라 크기를 똑같이 맞춰요. 가로·세로 배치는 따로 저장돼요.")) {
                    com.piggyemul.n3ds.pad.PadEditActivity.open(this, game, gameName)
                }
                note(if (game == null) L.t("모든 게임에 쓰는 배치예요. 게임별 배치를 따로 정한 게임은 그 배치를 써요. 일반 실행과 리컴파일 실행이 같은 배치를 써요.")
                    else L.t("이 게임만의 배치예요. 정하지 않으면 공통 배치를 따라요. 리컴파일 실행의 게임 중 메뉴에서 옮긴 위치도 이 게임 배치로 저장돼 일반 실행에 그대로 나오고, 반대도 마찬가지예요."))
            }
            "graphics" -> {
                opt(Options.RENDERER)
                row(L.t("GPU 드라이버"), if (Drivers.systemLabel().contains("Adreno")) L.t("Vulkan일 때 써요. Adreno용 Mesa Turnip이 앱에 들어 있어요.") else L.t("Vulkan일 때 써요."), { driverLabel() }) { nextDriver() }
                if (game == null) {
                    row(L.t("드라이버 설치"), L.t("드라이버 zip 파일을 고르면 설치하고 바로 선택해요.")) {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3)
                    }
                    row(L.t("설치한 드라이버 지우기"), L.t("드라이버 설치로 넣은 드라이버를 기기에서 지워요. 내장 Turnip은 지울 수 없어요.")) { removeDrivers() }
                }
                opt(Options.ASYNC_SHADERS)
                opt(Options.SHADER_CACHE)
                opt(Options.ACCURATE_MUL)
            }
            "textures" -> {
                val root = com.piggyemul.n3ds.az.AzConfig.textureRoot(this)
                com.piggyemul.n3ds.az.AzConfig.loadDir(this)
                com.piggyemul.n3ds.az.AzConfig.dumpDir(this)
                opt(Options.CUSTOM_TEX)
                opt(Options.PRELOAD_TEX)
                opt(Options.DUMP_TEX)
                section(L.t("폴더"))
                note(L.t("폴더 구조는 Azahar와 같아요. Azahar용 텍스처 팩을 그대로 넣으면 돼요.\n\n") +
                    L.f("교체: {0}/load/textures/<게임 ID>/\n", root.absolutePath) +
                    L.f("덤프: {0}/dump/textures/<게임 ID>/\n\n", root.absolutePath) +
                    L.t("덤프한 그림을 고쳐 쓸 때는 게임 ID 폴더를 pack.json과 함께 통째로 교체 폴더에 넣어 주세요.\n\n") +
                    L.f("게임 ID는 16자리예요(예: 00040000001B5000). PC에 연결하면 내부 저장소 › Android › data › {0} › files 에서 보여요.\n", packageName) +
                    L.t("일반 실행에서만 써요."))
            }
            "system" -> {
                if (game == null) row(L.t("앱 언어"), L.t("앱 화면에 쓰는 언어예요. 바꾸면 앱이 다시 켜져요."), { L.label(this) }) { L.pick(this) }
                opt(Options.NEW3DS)
                opt(Options.REGION)
                opt(Options.LANGUAGE)
                if (game == null) {
                    row(Options.THEME.label, Options.THEME.help, { Options.label(Options.THEME, Options.global(this, Options.THEME)) }) {
                        Options.next(this, null, Options.THEME)
                        Ui.load(this)
                        recreate()
                    }
                    row(L.t("사용자 이름"), L.t("게임에 보이는 본체 이름이에요(최대 10자)."), { Options.name(this) }) { editName() }
                }
                note(L.t("지역·언어·이름은 리컴파일 실행에도 처음 값으로 넘어가요. 게임 중 메뉴에서 바꾸면 그 게임은 바꾼 값을 써요."))
            }
            "performance" -> {
                opt(Options.SPEED)
                opt(Options.CPU_CLOCK)
                opt(Options.SKIP_DUPLICATE)
                note(L.t("메모리: New 3DS 모드를 켜면 게임이 쓸 수 있는 메모리가 늘어나요(시스템). 리컴파일 실행의 작은 텍스처 캐시 등은 게임 중 메뉴 › 고급 설정에 있어요."))
            }
            "mode" -> {
                row(L.t("기본 실행 모드"), L.t("게임별 설정이 없는 게임에 적용돼요."), { if (Library.global(this, "recompile", false)) L.t("리컴파일 실행") else L.t("일반 실행") }) {
                    Library.setGlobal(this, "recompile", !Library.global(this, "recompile", false))
                }
            }
            "files" -> files()
            "about" -> {
                row(L.t("버전"), null, { version ?: "" }) {}
                row(L.t("처음 설정 다시 하기"), L.t("국가·언어, 화면, 그래픽, 롬 폴더를 단계별로 정해요.")) { SetupActivity.open(this) }
                row(L.t("지금 업데이트 확인"), L.t("GitHub 릴리스(ccs21/piggy_emul)에서 받아요.")) { Updater.check(this, force = true, then = null) }
                row(L.t("앱·게임을 켤 때 자동 확인"), null, { if (Library.global(this, "autoUpdate", true)) L.t("켬") else L.t("끔") }) {
                    Library.setGlobal(this, "autoUpdate", !Library.global(this, "autoUpdate", true))
                }
                section(L.t("오픈 소스"))
                row(L.t("소스 코드"), L.t("이 앱은 GPL-3.0 자유 소프트웨어예요. github.com/ccs21/piggy_emul")) {
                    try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/ccs21/piggy_emul"))) } catch (_: Exception) {}
                }
                row(L.t("오픈 소스 라이선스"), L.t("앱에 들어간 오픈 소스와 글꼴의 라이선스")) { licenses() }
            }
        }
    }

    /** 앱에 들어간 라이선스 파일 목록 → 고르면 전문. */
    private fun licenses() {
        val names = linkedMapOf(
            "AZAHAR-LICENSE.txt" to L.t("Azahar (일반 실행 코어, GPL-3.0)"),
            "AZAHAR-RF-LICENSE.txt" to L.t("Azahar-RF (일반 실행 코어, GPL-3.0)"),
            "AZAHAR-THIRD-PARTY.txt" to L.t("일반 실행 코어가 쓰는 라이브러리"),
            "POCKET-NATIVE-LICENSE.txt" to L.t("Pocket Native (리컴파일 실행, MIT)"),
            "POCKET-NATIVE-CREDITS.md" to L.t("Pocket Native 만든 사람들"),
            "POCKET-NATIVE-THIRD_PARTY_LICENSES.txt" to L.t("리컴파일 실행이 쓰는 라이브러리"),
            "licenses/Mesa-Turnip-MIT.txt" to L.t("Mesa Turnip 드라이버 (MIT)"),
            "fonts/MPLUSRounded1c-OFL.txt" to L.t("M PLUS Rounded 1c 글꼴 (OFL)"),
            "POCKET-NATIVE-OFL-GowunDodum.txt" to L.t("고운돋움 글꼴 (OFL)"),
        ).filterKeys { name -> try { assets.open(name).close(); true } catch (_: Exception) { false } }
        val files = names.keys.toList()
        android.app.AlertDialog.Builder(this, Ui.DIALOG)
            .setTitle(L.t("오픈 소스 라이선스"))
            .setItems(names.values.toTypedArray()) { _, which ->
                val text = try { assets.open(files[which]).bufferedReader().readText() } catch (_: Exception) { "" }
                val view = android.widget.TextView(this).apply {
                    this.text = text; textSize = 12f; setTextColor(Ui.TEXT); setPadding(40, 24, 40, 24); setTextIsSelectable(true)
                }
                android.app.AlertDialog.Builder(this, Ui.DIALOG)
                    .setTitle(names.values.toList()[which])
                    .setView(android.widget.ScrollView(this).apply { addView(view) })
                    .setPositiveButton(L.t("닫기"), null)
                    .show()
            }
            .setNegativeButton(L.t("닫기"), null)
            .show()
    }

    /** 화면 배치 미리보기 그림(현재 값, 게임별이면 이 게임 값). */
    private fun preview(kind: LayoutPreview.Kind, opt: Options.Opt?) {
        val v = LayoutPreview(this).apply { this.kind = kind; isFocusable = false }
        list.addView(v, android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dp(this@SettingsActivity, 6) })
        if (opt != null) onRefresh { v.layout = Options.get(this, game, opt) }
    }

    /** 값 줄 하나: 누를 때마다 다음 값. 게임별이면 "공통 설정 따름"이 맨 앞. */
    private fun opt(opt: Options.Opt) {
        val g = game
        row(opt.label, opt.help, {
            if (g == null) Options.label(opt, Options.global(this, opt))
            else Options.own(this, g, opt)?.let { Options.label(opt, it) } ?: L.f("공통 ({0})", Options.label(opt, Options.global(this, opt)))
        }) { Options.next(this, g, opt) }
    }

    /**
     * 가상 패드 켜기·진하기: 앱 설정(prefs)이 아니라 리컴파일 엔진과 같은 배치 파일에 저장한다
     * (공통 files/config/touch.toml, 게임별 files/config/touch/<게임>.toml). 게임별 값이 없으면 공통을 따름.
     */
    private fun padRows() {
        val g = game
        val pad = com.piggyemul.n3ds.pad.Pad
        fun own() = pad.load(pad.fileFor(this, g))
        val onLabel = { v: Boolean -> if (v) L.t("켬") else L.t("끔") }
        val alphas = listOf(100f to L.t("보통"), 60f to L.t("연하게"), 160f to L.t("진하게"))
        val alphaLabel = { v: Float -> alphas.firstOrNull { it.first == v }?.second ?: "${v.toInt()}%" }
        row(L.t("가상 패드"), L.t("화면에 버튼을 그려 손가락으로 조작해요. 게임패드를 누르면 저절로 숨고, 화면을 터치하면 다시 나와요."), {
            val v = own().on
            when {
                v != null -> onLabel(v)
                g != null -> L.f("공통 ({0})", onLabel(pad.on(this, null)))
                else -> onLabel(true)
            }
        }) {
            pad.change(this, g) { f ->
                // 공통: 켬 ↔ 끔. 게임별: 공통 따름 → 켬 → 끔 → 공통 따름
                f.on = if (g == null) !(f.on ?: true) else when (f.on) { null -> true; true -> false; false -> null }
            }
        }
        row(L.t("가상 패드 진하기"), L.t("버튼이 게임 화면을 가리는 정도예요."), {
            val v = own().alpha
            when {
                v != null -> alphaLabel(v)
                g != null -> L.f("공통 ({0})", alphaLabel(pad.alpha(this, null)))
                else -> alphaLabel(100f)
            }
        }) {
            pad.change(this, g) { f ->
                val i = alphas.indexOfFirst { it.first == f.alpha }
                f.alpha = when {
                    g != null && i == alphas.size - 1 -> null
                    else -> alphas[(i + 1) % alphas.size].first
                }
            }
        }
    }

    private fun driverLabel(): String {
        val g = game
        if (g != null && Options.ownDriver(this, g) == null) return L.f("공통 ({0})", driverName(Options.driver(this, null)))
        return driverName(Options.driver(this, g))
    }

    private fun driverName(id: String): String {
        val system = L.f("기기 기본 · {0}", Drivers.systemLabel()).removeSuffix(L.t(" · 기기 기본"))
        if (id == "system" || id.isEmpty()) return system
        return Drivers.list(this).firstOrNull { it.id == id }?.name ?: system
    }

    /** 직접 설치한 드라이버를 골라 파일째 지운다. 그 드라이버를 쓰던 설정(공통·게임별)은 기기 기본으로. */
    private fun removeDrivers() {
        val mine = Drivers.list(this).filter { it.id != Drivers.BUNDLED && it.id != Drivers.BUNDLED_RF }
        if (mine.isEmpty()) { android.widget.Toast.makeText(this, L.t("지울 드라이버가 없어요"), android.widget.Toast.LENGTH_SHORT).show(); return }
        val pick = BooleanArray(mine.size)
        android.app.AlertDialog.Builder(this, Ui.DIALOG)
            .setTitle(L.t("지울 드라이버 고르기"))
            .setMultiChoiceItems(mine.map { it.name }.toTypedArray(), pick) { _, i, on -> pick[i] = on }
            .setNegativeButton(L.t("취소"), null)
            .setPositiveButton(L.t("지우기")) { _, _ ->
                val gone = mine.filterIndexed { i, _ -> pick[i] }.map { it.id }.toSet()
                if (gone.isEmpty()) return@setPositiveButton
                for (id in gone) Drivers.delete(this, id)
                val prefs = Library.prefs(this)
                val e = prefs.edit()
                for ((k, v) in prefs.all) if (k.endsWith("driver") && v is String && v in gone) {
                    if (k == Options.globalKey("driver")) e.putString(k, "system") else e.remove(k)
                }
                e.apply()
                android.widget.Toast.makeText(this, L.f("{0}개 지웠어요", gone.size), android.widget.Toast.LENGTH_SHORT).show()
                refreshAll()
            }
            .show()
    }

    private fun nextDriver() {
        Drivers.ensureBundled(this)
        val ids = listOf("system") + Drivers.list(this).map { it.id }
        val g = game
        if (g == null) {
            val i = ids.indexOf(Options.driver(this, null))
            Options.setDriver(this, null, ids[(i + 1) % ids.size])
        } else {
            val own = Options.ownDriver(this, g)
            val i = if (own == null) -1 else ids.indexOf(own)
            Options.setDriver(this, g, if (i + 1 >= ids.size) null else ids[i + 1])
        }
    }

    private fun editName() {
        val input = EditText(this).apply { setText(Options.name(this@SettingsActivity)); setSingleLine(); setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED) }
        AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
            .setTitle(L.t("사용자 이름"))
            .setView(input)
            .setPositiveButton(L.t("저장")) { _, _ -> Options.setName(this, input.text.toString().trim().ifEmpty { Options.NAME_DEFAULT }); refreshAll() }
            .setNegativeButton(L.t("취소"), null)
            .show()
    }

    private fun files() {
        section(L.t("롬 폴더"))
        for (tree in Library.romFolders(this)) {
            row(folderName(tree), L.t("누르면 목록에서 빼요(파일은 그대로).")) {
                AlertDialog.Builder(this, com.piggyemul.n3ds.Ui.DIALOG)
                    .setMessage(L.f("{0} 폴더를 목록에서 뺄까요? 파일은 지워지지 않아요.", folderName(tree)))
                    .setPositiveButton(L.t("빼기")) { _, _ -> Library.removeRomFolder(this, tree); recreate() }
                    .setNegativeButton(L.t("취소"), null)
                    .show()
            }
        }
        row(L.t("+ 롬 폴더 추가"), L.t("여러 폴더를 등록할 수 있어요.")) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1)
        }
        section(L.t("설치"))
        row(L.t("CIA 설치"), L.t("게임 업데이트·DLC·게임(.cia)을 설치해요. 일반 실행에서 쓰여요.")) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 4)
        }
        row(L.t("콘솔 키 (aes_keys.txt)"), L.t("암호화된 게임·CIA에 필요해요."), { if (Library.keysFile(this).isFile) L.t("있음") else L.t("없음") }) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2)
        }
    }

    private fun folderName(tree: Uri): String = try {
        DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').ifEmpty { L.t("SD카드") }
    } catch (_: Exception) { tree.toString() }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (result != RESULT_OK || data == null) return
        if (request == 4) {
            val uris = ArrayList<Uri>()
            data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
            if (uris.isEmpty()) data.data?.let(uris::add)
            if (uris.isNotEmpty()) startActivity(Intent(this, CiaActivity::class.java)
                .putParcelableArrayListExtra("uris", uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .also { i -> i.clipData = android.content.ClipData.newRawUri("cia", uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } } })
            return
        }
        val uri = data.data ?: return
        when (request) {
            1 -> { Library.addRomFolder(this, uri); recreate() }
            3 -> {
                val id = try { Drivers.import(this, uri) } catch (e: Exception) { null }
                if (id == null) {
                    Toast.makeText(this, L.t("드라이버 zip을 읽을 수 없어요 (meta.json 필요)"), Toast.LENGTH_LONG).show()
                } else {
                    Options.setDriver(this, null, id)
                    Toast.makeText(this, L.t("설치하고 선택했어요"), Toast.LENGTH_SHORT).show()
                }
            }
            2 -> try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val to = Library.keysFile(this)
                    File(to.path + ".part").outputStream().use { input.copyTo(it) }
                    File(to.path + ".part").renameTo(to)
                }
                Toast.makeText(this, L.t("콘솔 키를 넣었어요"), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, L.f("읽을 수 없음: {0}", e.message), Toast.LENGTH_LONG).show()
            }
        }
        refreshAll()
    }
}

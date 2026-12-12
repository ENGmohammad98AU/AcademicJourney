package com.academicjourney.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.academicjourney.app.data.*
import com.academicjourney.app.domain.*

private enum class ResultFilter(val label: String) {
    ALL("الكل"), PASSED("ناجحة"), FAILED("راسبة"), INCOMPLETE("غير مكتملة");
    fun matches(c: CourseEntity, p: ProgramEntity) = when (this) {
        ALL -> true
        PASSED -> GradeCalculator.calculate(c, p).isPassed == true
        FAILED -> GradeCalculator.calculate(c, p).isPassed == false
        INCOMPLETE -> GradeCalculator.calculate(c, p).isPassed == null
    }
}

private fun termTitle(semester: Int) = when (semester) {
    1 -> "الفصل الأول"
    2 -> "الفصل الثاني"
    else -> "الفصل $semester"
}

@Composable
internal fun ProgramMaterials(program: ProgramEntity, courses: List<CourseEntity>,
    events: List<AcademicEventEntity>, vm: AcademicViewModel, onBack: () -> Unit,
    onSave: (CourseEntity) -> Unit, onSchedule: (Long) -> Unit, onSummary: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("program_terms", Context.MODE_PRIVATE) }
    val id = program.id
    var year by rememberSaveable(id) { mutableIntStateOf(prefs.getInt("year:$id", -1)) }
    var semester by rememberSaveable(id) { mutableIntStateOf(prefs.getInt("semester:$id", -1)) }
    var choosing by rememberSaveable(id) { mutableStateOf(false) }
    var query by rememberSaveable(id) { mutableStateOf("") }
    var filter by rememberSaveable(id) { mutableStateOf(ResultFilter.ALL) }
    var expanded by rememberSaveable(id) { mutableStateOf<Long?>(null) }
    var archive by rememberSaveable(id) { mutableStateOf(false) }
    val drafts = rememberSaveableStateHolder()
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val yearCourses = courses.filter { it.academicYear == year }
    val term = yearCourses.filter { it.semester == semester }
    val searching = query.isNotBlank() || filter != ResultFilter.ALL
    val showYears = !searching && (choosing || term.isEmpty())
    val displayed = remember(query, filter, courses, program, year, semester) {
        if (searching) courses.filter { CourseSearch.matches(it, query) && filter.matches(it, program) }
        else term
    }
    fun reset() {
        focus.clearFocus()
        expanded = null
        query = ""
        filter = ResultFilter.ALL
        list.requestScrollToItem(0)
    }
    fun select(y: Int, s: Int) {
        reset()
        year = y
        semester = s
        choosing = false
        prefs.edit { putInt("year:$id", y); putInt("semester:$id", s) }
    }
    fun closeDetails() {
        focus.clearFocus()
        val row = displayed.indexOfFirst { it.id == expanded }
        expanded = null
        if (row >= 0) list.requestScrollToItem(1 + row / 2)
    }
    fun back() {
        when {
            expanded != null -> closeDetails()
            searching -> reset()
            choosing -> { reset(); choosing = false }
            else -> onBack()
        }
    }
    BackHandler(enabled = expanded != null || searching || choosing, onBack = ::back)
    JourneyPage(program.name, ::back) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (showYears) {
                    Text("اختر السنة", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    if (choosing) TextButton(onClick = ::back) { Text("إلغاء") }
                } else {
                    TextButton(onClick = { reset(); choosing = term.isNotEmpty() },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) {
                        Icon(Icons.Rounded.GridView, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("تغيير السنة أو الفصل", textAlign = TextAlign.Center)
                    }
                }
                TextButton(onClick = onSummary, modifier = Modifier.weight(0.85f), contentPadding = PaddingValues(2.dp)) {
                    Text("الملخص والتقارير", textAlign = TextAlign.Center)
                }
                val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
                if (scrolled) IconButton(onClick = { focus.clearFocus(); list.requestScrollToItem(0) }) {
                    Icon(Icons.Rounded.Search, "العودة إلى البحث")
                }
            }
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp)) {
                item("controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProgramSearch(query, searching, { query = it; expanded = null }, ::reset) {
                            filter = it; expanded = null; focus.clearFocus()
                        }
                        if (searching) {
                            Text("كل سنوات البرنامج • ${filter.label} • النتائج: ${displayed.size}",
                                style = MaterialTheme.typography.bodySmall)
                        } else if (!showYears) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                yearCourses.map { it.semester }.distinct().sorted().forEach { s ->
                                    FilterChip(s == semester, { select(year, s) }, modifier = Modifier.weight(1f),
                                        label = { Text(termTitle(s), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) })
                                }
                            }
                            Text("السنة ${arabicOrdinal(year)} • المواد: ${term.size} • معدل الفصل: ${GradeExplanation.number(GradeCalculator.average(term, program))}",
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (showYears) {
                    items(courses.map { it.academicYear }.distinct().sorted().chunked(2)) { pair ->
                        TileRow(pair) { y, modifier ->
                            YearTile(y, courses.filter { it.academicYear == y }, program, modifier) { select(y, it) }
                        }
                    }
                } else {
                    if (displayed.isEmpty()) item { Text("لا توجد مادة مطابقة في هذا البرنامج.") }
                    displayed.chunked(2).forEachIndexed { index, pair ->
                        item("pair:${pair.first().id}") {
                            TileRow(pair) { c, modifier ->
                                key(c.id) {
                                    CourseTile(c, program, events, vm, modifier, searching, expanded == c.id, onSchedule) {
                                        if (expanded == c.id) closeDetails() else {
                                            focus.clearFocus()
                                            vm.rememberCourse(c.id)
                                            expanded = c.id
                                            list.requestScrollToItem(index + 1)
                                        }
                                    }
                                }
                            }
                        }
                        pair.firstOrNull { it.id == expanded }?.let { c ->
                            item("details:${c.id}") {
                                drafts.SaveableStateProvider(c.id) {
                                    CourseAccordion(c, program, true, ::closeDetails, onSave, vm, onSchedule, belowTiles = true)
                                }
                            }
                        }
                    }
                    if (!searching) item {
                        OutlinedButton(onClick = { archive = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("حفظ لقطة هذا الفصل في الأرشيف")
                        }
                    }
                }
            }
        }
    }
    if (archive) {
        var label by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { archive = false },
            title = { Text("أرشفة ${termTitle(semester)} • السنة ${arabicOrdinal(year)}") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("تُحفظ لقطة ثابتة للدرجات الحالية وتاريخها. يمكنك متابعة تعديل درجاتك بعد الأرشفة.")
                OutlinedTextField(label, { label = it }, label = { Text("اسم اللقطة (اختياري)") })
            } },
            confirmButton = { TextButton(onClick = { vm.archive(id, year, semester, label); archive = false }) { Text("حفظ اللقطة") } },
            dismissButton = { TextButton(onClick = { archive = false }) { Text("إلغاء") } })
    }
}

@Composable
private fun ProgramSearch(query: String, searching: Boolean, onQuery: (String) -> Unit,
    onClear: () -> Unit, onFilter: (ResultFilter) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(),
        label = { Text("بحث بالاسم أو الرقم أو الرمز") }, singleLine = true,
        shape = RoundedCornerShape(16.dp),
        leadingIcon = { if (searching) IconButton(onClick = onClear) {
            Icon(Icons.Rounded.Close, "مسح البحث والتصفية")
        } else Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.Tune, "تصفية مواد البرنامج") }
                DropdownMenu(menu, { menu = false }) {
                    ResultFilter.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) }, onClick = { menu = false; onFilter(option) })
                    }
                }
            }
        })
}

@Composable
private fun <T> TileRow(pair: List<T>, tile: @Composable (T, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        pair.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
        if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun YearTile(year: Int, courses: List<CourseEntity>, program: ProgramEntity, modifier: Modifier, open: (Int) -> Unit) {
    val semesters = courses.map { it.semester }.distinct().sorted()
    val name = "السنة ${arabicOrdinal(year)}"
    val passed = courses.count { GradeCalculator.calculate(it, program).isPassed == true }
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            Column(Modifier.fillMaxWidth().weight(1f).clickable { open(semesters.first()) }) {
                Image(painterResource(yearImage(year)), null, Modifier.fillMaxWidth().height(54.dp), contentScale = ContentScale.Crop)
                Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
                    Text(name, fontWeight = FontWeight.Bold)
                    Text("ناجح: $passed من ${courses.size}", style = MaterialTheme.typography.bodySmall)
                    Text("المعدل: ${GradeExplanation.number(GradeCalculator.average(courses, program))}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.fillMaxWidth()) {
                semesters.forEach { s ->
                    TextButton(onClick = { open(s) }, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f).semantics { contentDescription = "$name، ${termTitle(s)}" }) {
                        Text("ف$s")
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseTile(c: CourseEntity, p: ProgramEntity, events: List<AcademicEventEntity>, vm: AcademicViewModel,
    modifier: Modifier, searching: Boolean, expanded: Boolean, onSchedule: (Long) -> Unit, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = colors.surface,
        border = if (expanded) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant)) {
        Column {
            Column(Modifier.fillMaxWidth().weight(1f).clickable(
                onClickLabel = if (expanded) "طي التفاصيل" else "فتح الدرجات والملاحظات", onClick = onToggle
            ).padding(start = 11.dp, end = 11.dp, top = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(courseImage(c, p)), null, Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)),
                        contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(6.dp))
                    Text(c.code, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
                }
                Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (searching) Text("السنة ${arabicOrdinal(c.academicYear)} • ف${c.semester}", style = MaterialTheme.typography.bodySmall)
                c.creditHours?.let { Text("$it ساعات", style = MaterialTheme.typography.bodySmall) }
                CourseResult(c, p)
            }
            CourseDates(c, p, events, vm, onSchedule)
        }
    }
}

@Composable
internal fun CourseDates(c: CourseEntity, p: ProgramEntity, events: List<AcademicEventEntity>,
    vm: AcademicViewModel, onSchedule: (Long) -> Unit) {
    val mine = events.filter { it.courseId == c.id }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val next = mine.filter { it.startsAt >= now }.minByOrNull { it.startsAt }
    LaunchedEffect(next?.startsAt) {
        if (next != null) {
            kotlinx.coroutines.delay((next.startsAt - System.currentTimeMillis() + 1).coerceAtLeast(1))
            now = System.currentTimeMillis()
        }
    }
    var adding by rememberSaveable(c.id) { mutableStateOf(false) }
    var editing by rememberSaveable(c.id) { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    if (next != null) {
        Surface(color = colors.primaryContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.clickable(onClickLabel = "تعديل الموعد") { editing = next.id }
                .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(next.title, style = MaterialTheme.typography.labelMedium, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(journeyDate(next.startsAt), style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp))
            }
        }
    }
    HorizontalDivider()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { vm.rememberCourse(c.id); adding = true },
            modifier = Modifier.weight(1f).semantics { contentDescription = "إضافة موعد: ${c.name}" },
            contentPadding = PaddingValues(horizontal = 3.dp)) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Text("إضافة موعد", style = MaterialTheme.typography.labelMedium)
        }
        if (mine.isNotEmpty()) IconButton(onClick = { onSchedule(c.id) }) {
            Icon(Icons.AutoMirrored.Rounded.EventNote, "كل مواعيد ${c.name}", tint = colors.primary)
        }
    }
    val event = mine.firstOrNull { it.id == editing }
    if (adding || event != null) EventEditor(event, c.id, listOf(c), listOf(p), vm) {
        editing = null; adding = false
    }
}

package dev.suhaim.splitmate

import android.os.Bundle
import android.graphics.Bitmap
import android.app.DatePickerDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.abs

class MainActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SplitMate() }
    }
}

val pine = Color(0xff124e42)
val lime = Color(0xffdeff92)
val warm = Color(0xfff5f6f1)
val inks = listOf(Color(0xffffdfa4),Color(0xffcde5ff),Color(0xffe2dbff),Color(0xffffd8cd),Color(0xffd9efce))
val corners = RoundedCornerShape(22.dp)
val colors @Composable get() = MaterialTheme.colorScheme

@Composable
fun SplitMate(model: LedgerModel = viewModel()) {
    val light = lightColorScheme(background=warm,surface=Color.White,primary=pine,onPrimary=Color.White,
        onSurface=Color(0xff192e28),onBackground=Color(0xff192e28),onSurfaceVariant=Color(0xff687771),
        secondaryContainer=Color(0xffe0efdb),onSecondaryContainer=pine)
    val night = darkColorScheme(background=Color(0xff101c19),surface=Color(0xff1e2f29),primary=lime,
        onPrimary=pine,secondaryContainer=Color(0xff31483f),onSecondaryContainer=lime)
    MaterialTheme(colorScheme=if(model.dark) night else light) {
        Surface(color=colors.background,modifier=Modifier.fillMaxSize()) { Workspace(model) }
    }
}

@Composable
fun Workspace(m: LedgerModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val g = m.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var panel by rememberSaveable { mutableStateOf("") }
    var detail by remember { mutableStateOf<Entry?>(null) }
    var pay by remember { mutableStateOf<Transfer?>(null) }
    val snack = remember { SnackbarHostState() }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.let(m::scan)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri!=null && g!=null) scope.launch {
            m.message = runCatching {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { report(g,it) }
                }
                "PDF saved"
            }.getOrDefault("Could not write PDF")
        }
    }
    LaunchedEffect(m.message) {
        if (m.message.isNotBlank()) { snack.showSnackbar(m.message); m.message = "" }
    }

    Scaffold(containerColor=colors.background,snackbarHost={ SnackbarHost(snack) },
        bottomBar={
            NavigationBar(containerColor=colors.surface) {
                listOf("Overview" to Icons.Default.Home,"Balances" to Icons.Default.Person,
                    "Insights" to Icons.Default.DateRange,"Groups" to Icons.Default.List).forEachIndexed { i, (label,icon) ->
                    NavigationBarItem(tab==i,{tab=i},icon={Icon(icon,null)},label={Text(label,fontSize=11.sp)})
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal=19.dp)) {
            Row(Modifier.fillMaxWidth().height(65.dp), verticalAlignment=Alignment.CenterVertically) {
                Image(androidx.compose.ui.res.painterResource(R.drawable.logo),null,Modifier.size(35.dp).clip(RoundedCornerShape(11.dp)))
                Text("SplitMate",fontSize=22.sp,letterSpacing=(-0.8).sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.padding(start=9.dp).weight(1f))
                IconButton({panel="settings"}) { Icon(Icons.Default.Settings,"Settings") }
            }
            if (!m.ready) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
            AnimatedContent(if (g==null) 3 else tab,label="dashboard") { active ->
                if (g==null || active==3) {
                    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        item { Title("Your groups") }
                        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button({panel="new"},Modifier.weight(1f)) { Text("New group") }
                            OutlinedButton({scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setOrientationLocked(false).setBeepEnabled(false).setPrompt("Scan a SplitMate invite"))},Modifier.weight(1f)) { Text("Join by QR") }
                        } }
                        items(m.groups,key={it.key}) { group ->
                            Surface(onClick={m.select(group);tab=0},shape=corners) {
                                Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(group.name,fontWeight=FontWeight.Bold,fontSize=17.sp)
                                        Note("${group.members.size} members  ·  ${group.entries.size} entries")
                                    }
                                    Text(money(group.spending()),fontWeight=FontWeight.Bold)
                                }
                            }
                        }
                        if (m.groups.isEmpty()) item { TextButton({ m.save(example());tab=0 }) { Text("Explore a sample trip") } }
                    }
                } else key(g.key) {
                    LazyColumn(verticalArrangement=Arrangement.spacedBy(13.dp),contentPadding=PaddingValues(bottom=28.dp)) {
                        item { Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { tab=3 }) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(g.name,fontWeight=FontWeight.Bold,fontSize=24.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,false))
                                    Icon(Icons.Default.ArrowDropDown,"Switch group")
                                }
                                Note("${g.members.size} members   /   PKR")
                            }
                            IconButton({panel="qr"}) { Icon(Icons.Default.Share,"Share group QR") }
                            IconButton({panel="manage"}) { Icon(Icons.Default.MoreVert,"Manage group") }
                        } }
                        when(active) {
                            0 -> {
                                item { Hero(g) {panel="expense"} }
                                item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                    Action("Settle up",Icons.Default.Check,Modifier.weight(1f)){tab=1}
                                    Action("Save PDF",Icons.Default.Send,Modifier.weight(1f)){export.launch("SplitMate-${LocalDate.now()}.pdf")}
                                } }
                                item { Title("Activity") }
                                if(g.entries.isEmpty()) item { Note("Add an expense to start splitting costs.") }
                                items(g.entries.sortedByDescending { it.date },key={it.key}) { e ->
                                    ActivityRow(e) { detail=e }
                                }
                            }
                            1 -> {
                                val suggestions = g.suggestions()
                                item { Title(if (suggestions.isEmpty()) "All settled" else "Who pays whom") }
                                items(suggestions) { t ->
                                    Surface(shape=corners,onClick={pay=t}) {
                                        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) { Text(t.from+" → "+t.to,fontWeight=FontWeight.Bold); Note("Tap to record payment") }
                                            Text(money(t.amount),fontWeight=FontWeight.Bold,color=colors.primary)
                                        }
                                    }
                                }
                                item { Title("Member balances") }
                                items(g.balances().toList()) { (name,net) ->
                                    Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                                        CircleLabel(name.take(1).uppercase(),inks[g.members.indexOf(name)%5])
                                        Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                                            Text(name,fontWeight=FontWeight.Bold)
                                            Note(if(net>0)"Gets back" else if(net<0)"Owes" else "Settled")
                                        }
                                        Text(money(abs(net)),fontWeight=FontWeight.Bold)
                                    }
                                }
                            }
                            else -> item { Analytics(g) }
                        }
                    }
                }
            }
        }
    }
    fun dismiss() { panel="" }
    if(panel=="new") GroupForm({ dismiss() }) { m.save(it);tab=0;dismiss() }
    if(panel=="settings") Sheet("Preferences", {dismiss()}) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Dark theme",Modifier.weight(1f)); Switch(m.dark,{m.switchTheme()})
        }
        if (FirebaseBackup.enabled) CloudPanel(g) { m.incoming=it; dismiss() } else Note("SplitMate 1.0   /   PKR\nRecords stay on this phone. Share QR codes and reports only with trusted members.")
    }
    if (g!=null) {
        when(panel) {
            "expense" -> ExpenseForm(g,{dismiss()}) { m.save(g.add(it));dismiss() }
            "manage" -> Sheet("Group members",{dismiss()}) {
                Note(g.members.joinToString("  ·  "))
                var name by rememberSaveable { mutableStateOf("") }
                Field(name,{name=it.take(20)},"New member")
                Button({
                    m.save(g.copy(members=g.members+name.trim()));dismiss()
                }, enabled=clean(name.trim(),20) && g.members.none { it.equals(name.trim(),true) } && g.members.size<20) {Text("Add member")}
                Note("New members only share future expenses.")
                TextButton({panel="delete"}) {Text("Remove group",color=colors.error)}
            }
            "delete" -> Confirm("Remove "+g.name+"?","This deletes the local copy and all of its entries.","Remove",{dismiss()}) {m.save(g,true);dismiss();tab=3}
            "qr" -> Invite(g,{dismiss()})
        }
        detail?.let { e ->
            Sheet(e.title,{detail=null}) {
                Text(money(e.amount),fontSize=25.sp,fontWeight=FontWeight.Bold)
                Note(e.payer+" paid   /   "+e.date)
                e.shares().forEach { (name,n) -> Row { Text(name,Modifier.weight(1f)); Text(money(n)) } }
                var ask by remember { mutableStateOf(false) }
                TextButton({if(ask){m.save(g.drop(e));detail=null}else ask=true}) {
                    Text(if(ask)"Confirm removal" else "Remove entry",color=colors.error)
                }
            }
        }
        pay?.let { t ->
            Confirm("Record payment?",t.from+" paid "+money(t.amount)+" to "+t.to+". This records a payment already made.","Mark paid",{pay=null}) {
                m.save(g.add(t.record()));pay=null
            }
        }
    }
    m.incoming?.let { incoming ->
        val existing = m.groups.find {it.key==incoming.key}
        Confirm(if(existing==null)"Join "+incoming.name+"?" else "Merge shared activity?",
            "${incoming.members.size} members · ${incoming.entries.size} entries · ${incoming.removed.size} removals. Only accept from someone you trust.",
            "Import",{m.incoming=null}) {
            m.save(incoming);m.incoming=null;tab=0
        }
    }
}

@Composable fun Title(text:String) = Text(text,fontWeight=FontWeight.Bold,fontSize=19.sp,letterSpacing=(-0.4).sp)
@Composable fun Note(text:String) = Text(text,color=colors.onSurfaceVariant,fontSize=13.sp,lineHeight=19.sp)
@Composable fun CircleLabel(label:String,tint:Color) {
    Box(Modifier.size(43.dp).background(tint,CircleShape),contentAlignment=Alignment.Center) {
        Text(label,color=Color(0xff253c37),fontWeight=FontWeight.Bold,fontSize=17.sp)
    }
}
@Composable fun Action(label:String,icon:ImageVector,modifier:Modifier,action:()->Unit) {
    Surface(onClick=action,shape=RoundedCornerShape(16.dp),modifier=modifier) {
        Row(Modifier.padding(vertical=15.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
            Icon(icon,null,tint=colors.primary,modifier=Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
        }
    }
}
@Composable fun Hero(group: Group,add:()->Unit) {
    Box(Modifier.fillMaxWidth().clip(corners).background(Brush.linearGradient(listOf(Color(0xff0c4139),Color(0xff216653))))) {
        Canvas(Modifier.matchParentSize()) {
            val w=size.width
            val h=size.height
            drawCircle(lime,w*.067f,Offset(w*.81f,h*.28f))
            fun ridge(tint:Color,vararg points:Pair<Float,Float>) {
                val path=Path()
                path.moveTo(0f,h)
                points.forEach { path.lineTo(w*it.first,h*it.second) }
                path.lineTo(w,h)
                path.close()
                drawPath(path,tint)
            }
            ridge(Color(0xff81ac82),.28f to 1f,.66f to .47f,.71f to .53f,.91f to .23f,1f to .42f)
            ridge(Color(0xff427f67),.35f to 1f,.58f to .53f,.72f to .68f,.83f to .49f,.9f to .58f,1f to .43f)
            ridge(Color(0xff185343),.24f to 1f,.5f to .67f,.7f to .82f,.92f to .63f,1f to .72f)
            ridge(Color(0xff0a382f),.4f to 1f,.78f to .89f,1f to .73f)
            for(i in 0..10) {
                val x=.59f+i*.041f
                val base=1.02f-i*.022f
                val height=.12f+.033f*(i*7%5)
                val tree=Path()
                tree.moveTo(w*(x-.027f),h*base)
                tree.lineTo(w*x,h*(base-height))
                tree.lineTo(w*(x+.027f),h*base)
                tree.close()
                drawPath(tree,Color(0xff0a382f))
            }
        }
        Column(Modifier.padding(21.dp)) {
            Text("TOTAL GROUP SPEND",color=Color(0xffbde0d3),letterSpacing=1.3.sp,fontSize=11.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.height(7.dp))
            Text(money(group.spending()),fontWeight=FontWeight.Bold,fontSize=if(group.spending()>99999999)24.sp else 33.sp,color=Color.White,letterSpacing=(-1).sp)
            Text("${group.entries.count{ !it.payment }} expenses",color=Color.White,fontSize=13.sp)
            Spacer(Modifier.height(24.dp))
            Button(add,colors=ButtonDefaults.buttonColors(containerColor=lime,contentColor=pine)) {
                Icon(Icons.Default.Add,null,Modifier.size(18.dp))
                Text(" Add expense",fontWeight=FontWeight.Bold)
            }
        }
    }
}
@Composable fun ActivityRow(e:Entry,click:()->Unit) {
    val i=categories.indexOf(e.category)
    Surface(shape=RoundedCornerShape(17.dp),onClick=click) {
        Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            val glyphs = listOf("☕","↗","⌂","◇","•")
            CircleLabel(if(i<0)"✓" else glyphs[i],inks.getOrElse(i){lime})
            Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                Text(e.title,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                Note(if(e.payment)e.payer+" → "+e.people.first() else e.payer+" paid · "+e.category)
            }
            Column(horizontalAlignment=Alignment.End) {
                Text(money(e.amount),fontWeight=FontWeight.Bold,fontSize=14.sp)
                Note(e.date.format(DateTimeFormatter.ofPattern("d MMM")))
            }
        }
    }
}
@Composable fun Analytics(g: Group) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    val total=g.spending(month)
    Surface(shape=corners) {
        Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                TextButton({month=month.minusMonths(1)}){Text("‹",fontSize=25.sp)}
                Title(month.format(DateTimeFormatter.ofPattern("MMM yyyy")))
                TextButton({month=month.plusMonths(1)},enabled=month<YearMonth.now()){ Text("›",fontSize=25.sp) }
            }
            Note("Monthly expenses")
            Text(money(total),fontWeight=FontWeight.Bold,fontSize=30.sp)
            val previous=g.spending(month.minusMonths(1))
            Note("Previous month   "+money(previous))
            categories.forEachIndexed { i,c ->
                val amount=g.entries.filter { it.category==c && YearMonth.from(it.date)==month }.sumOf { it.amount }
                val proportion by animateFloatAsState(amount.toFloat()/maxOf(1L,total),tween(450),label="distribution")
                Row { Text(c,Modifier.weight(1f));Text(money(amount),fontWeight=FontWeight.Bold) }
                Box(Modifier.fillMaxWidth().height(11.dp).background(colors.background,CircleShape)) {
                    Box(Modifier.fillMaxWidth(proportion).fillMaxHeight().background(inks[i],CircleShape))
                }
            }
            Note("Recorded payments are excluded from spending.")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheet(title:String,close:()->Unit,content:@Composable ColumnScope.()->Unit) {
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=colors.surface) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start=22.dp,end=22.dp,bottom=32.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Title(title)
            content()
        }
    }
}
@Composable fun Confirm(title:String,body:String,submit:String,close:()->Unit,action:()->Unit) {
    AlertDialog(onDismissRequest=close,title={Title(title)},text={Text(body)},
        dismissButton={TextButton(close){Text("Cancel")}}, confirmButton={Button(action){Text(submit)}})
}
@Composable fun Field(value:String,update:(String)->Unit,label:String,numeric:Boolean=false) {
    OutlinedTextField(value,update,label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),
        keyboardOptions=KeyboardOptions(keyboardType=if(numeric)KeyboardType.Decimal else KeyboardType.Text))
}
@Composable fun GroupForm(close:()->Unit,save:(Group)->Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    val members=input.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    val valid=members.size in 2..20 && members.distinctBy {it.lowercase()}==members && members.all {clean(it,20)}
    Sheet("Create group",close) {
        Field(name,{name=it.take(32)},"Group name")
        Field(input,{input=it.take(440)},"Member names, separated by commas")
        Note("Use 2–20 unique names, up to 20 characters each. Example: Ali, Sara, Zain.")
        Button({save(Group(name.trim(),members))},Modifier.fillMaxWidth(),enabled=valid && clean(name.trim(),32)) {Text("Create group")}
    }
}
@Composable fun Choices(values:List<String>,selected:List<String>,choose:(String)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        values.forEach { item -> FilterChip(item in selected,{choose(item)},label={Text(item)}) }
    }
}
@Composable fun ExpenseForm(g:Group,close:()->Unit,save:(Entry)->Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var sum by rememberSaveable { mutableStateOf("") }
    var paid by rememberSaveable { mutableStateOf(g.members.first()) }
    var category by rememberSaveable { mutableStateOf(categories.first()) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var split by remember { mutableStateOf(g.members) }
    val ctx=LocalContext.current
    val amount=parseMoney(sum)
    Sheet("New expense",close) {
        Field(name,{name=it.take(44)},"What was it for?")
        Field(sum,{sum=it.take(12)},"Amount in PKR",true)
        if(sum.isNotEmpty() && amount==null) Note("Enter a positive amount with up to two decimals.")
        Text("Category",fontWeight=FontWeight.Bold)
        Choices(categories,listOf(category)){category=it}
        Text("Paid by",fontWeight=FontWeight.Bold)
        Choices(g.members,listOf(paid)){paid=it}
        Text("Split between · ${split.size}",fontWeight=FontWeight.Bold)
        Choices(g.members,split){ who -> split=if(who in split)split-who else split+who }
        if(amount!=null && split.isNotEmpty()){
            val base=amount/split.size
            Note(money(base)+" each"+if(amount%split.size!=0L)" + 1 paisa for the first ${amount%split.size} selected" else "")
        }
        OutlinedButton({
            DatePickerDialog(ctx,{_,y,mo,d ->date=LocalDate.of(y,mo+1,d)},date.year,date.monthValue-1,date.dayOfMonth).apply {
                datePicker.maxDate=System.currentTimeMillis()
                datePicker.minDate=LocalDate.of(1900,1,1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.show()
        }) {Text(date.toString())}
        Button({save(Entry(name.trim(),checkNotNull(amount),paid,split,category,date))},Modifier.fillMaxWidth(),
            enabled=amount!=null && split.isNotEmpty() && clean(name.trim(),44)){Text("Save expense")}
    }
}
@Composable fun Invite(g:Group,close:()->Unit) {
    val code=remember(g) {Exchange.invite(g)}
    Sheet("Share group",close) {
        Note("Scan from Groups → Join by QR. This shares names, expenses and removals. Scan again to merge updates.")
        if(code.length<=2500) {
            val bitmap=remember(code){BarcodeEncoder().encodeBitmap(code,BarcodeFormat.QR_CODE,900,900)}
            Image(bitmap.asImageBitmap(),"Invite QR code",Modifier.fillMaxWidth().aspectRatio(1f))
        } else Note("This ledger is too large for one QR. Export a PDF to share the report.")
        Button(close,Modifier.fillMaxWidth()){ Text("Done") }
    }
}



package dev.rankedgym

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Scanner can save an explicitly confirmed catalogue product; it never saves a diary row. */
@Composable
fun FoodScanner21(dao:FoodJournal20,close:()->Unit,onUse:(FoodProduct20)->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val english=LocalEnglish.current
    var mode by rememberSaveable {mutableStateOf("BARCODE")}
    var query by rememberSaveable {mutableStateOf("")}
    var match by remember {mutableStateOf<FoodProduct20?>(null)}
    var searched by rememberSaveable {mutableStateOf<String?>(null)}
    var camera by remember {mutableStateOf(false)}
    var picture by remember {mutableStateOf<Bitmap?>(null)}
    var crop by remember {mutableStateOf(ScannerCrop21())}
    var read by remember {mutableStateOf<LabelRead21?>(null)}
    var tentative by rememberSaveable {mutableStateOf(false)}
    var external by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    var done by remember {mutableStateOf(false)}
    var note by remember {mutableStateOf<String?>(null)}
    var gate by remember {mutableStateOf(BarcodeFrameGate21())}
    var revision by rememberSaveable {mutableStateOf(0)}
    val manualId=rememberSaveable { "label-" + UUID.randomUUID().toString() }
    val invalid=tr("Проверь цифры и контрольный разряд. Поддерживаются GTIN-8/12/13/14.",
        "Check the digits and check digit. GTIN-8/12/13/14 are supported.")
    val denied=tr("Доступ к камере не предоставлен. Можно выбрать фото или ввести данные.",
        "Camera access was not granted. Choose a photo or enter details manually.")
    val failed=tr("Не удалось выполнить действие. Ручной ввод доступен.",
        "That action didn't work. Manual entry is available.")
    val noCode=tr("Код не найден. Попробуй другой ракурс или введи цифры вручную.",
        "No code found. Retake from a different angle or type the digits.")
    val unavailable=tr("Распознавание не прочитало этикетку. Проверь свет, обрежь фото или введи вручную.",
        "Couldn't read the label. Reframe in better light, crop or enter values manually.")
    val checked=Barcode21.parse(query)

    fun accept(p:FoodProduct20) {
        if(!done) { done=true; picture=null; read=null; onUse(p) }
    }

    fun search(barcode:Barcode21) {
        val launched=barcode.printed
        query=launched; match=null; searched=null; note=null
        scope.launch {
            try {
                val result=dao.readCatalogue20().custom.firstOrNull { it.sourceId==barcode.sourceId }
                if(query==launched && mode=="BARCODE") { match=result; searched=barcode.canonical14 }
            } catch(e:CancellationException){throw e}
            catch(_:Exception){if(query==launched)note=failed}
        }
    }

    fun applyPhoto(photo:Bitmap) { picture=photo; crop=ScannerCrop21(); note=null; camera=false; read=null }
    val openCamera=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted) { gate=BarcodeFrameGate21(); camera=true } else note=denied
    }
    val pickPhoto=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if(uri!=null && !busy) scope.launch {
            busy=true
            try {
                val photo=withContext(Dispatchers.IO){decodePicked21(context.contentResolver,uri)}
                gate=BarcodeFrameGate21(); applyPhoto(photo)
            } catch(e:CancellationException){throw e}
            catch(_:Exception){note=failed}
            finally{busy=false}
        }
    }

    fun chooseMode(next:String) {
        if(!busy && mode!=next) {
            mode=next; picture=null; read=null; tentative=false; note=null; camera=false; external=false
            searched=null; match=null
        }
    }

    Sheet(tr("Штрихкод и этикетка","Barcode and label"),close) {
        WrapActions {
            Pill(tr("Штрихкод","Barcode"),mode=="BARCODE"){chooseMode("BARCODE")}
            Pill(tr("Фото этикетки","Label photo"),mode=="LABEL"){chooseMode("LABEL")}
        }
        Txt(tr("Камера и распознавание работают на устройстве. Фото не записывается в дневник.",
            "Camera and recognition work on this device. The diary does not store the photo."),14,Muted)
        if(!tentative && picture==null && !camera) WrapActions {
            Pill(tr("Открыть камеру","Open camera")){
                if(!busy) {
                    if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) {
                        gate=BarcodeFrameGate21(); camera=true
                    } else openCamera.launch(Manifest.permission.CAMERA)
                }
            }
            Pill(tr("Выбрать фото","Choose photo")){
                if(!busy) runCatching { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .onFailure {note=failed}
            }
        }
        if(camera && !tentative) {
            ScannerCapture21(::applyPhoto)
            Pill(tr("Закрыть камеру","Close camera")){camera=false}
        }
        if(mode=="BARCODE" && !tentative) {
            Field(tr("Цифры под штрихкодом","Digits below the barcode"),query,number=true){
                query=it.take(40); match=null; searched=null; external=false; note=null
            }
            if(query.isNotBlank() && checked==null) Txt(invalid,14,Accent)
            Primary(tr("Искать в моих продуктах","Find in my products"),checked!=null && !busy){ checked?.let(::search) }
            if(searched!=null && searched==checked?.canonical14) {
                val saved=match
                if(saved!=null) {
                    PairLine(tr("Мой справочник","My catalogue"),saved.label(english))
                    Primary(tr("Выбрать этот продукт","Use this product"),!done){ accept(saved) }
                } else {
                    Txt(tr("У этого кода нет продукта в твоём справочнике.","No product with this code in your catalogue."),14,Muted)
                    WrapActions {
                        Pill(tr("Создать продукт","Create product"),true){tentative=true;revision++}
                        Pill(tr("Искать во внешнем справочнике","Look up externally")){external=true}
                    }
                }
            }
        }
        if(mode=="LABEL" && !tentative && !camera) {
            if(!ScannerOcr21.abiSupported()) Txt(tr("Распознавание недоступно на этой архитектуре. Данные можно ввести вручную.",
                "Recognition is unavailable on this architecture. Manual entry still works."),14,Muted)
            Pill(tr("Заполнить вручную","Enter label values manually")){if(!busy){tentative=true;revision++}}
        }
        val photo=picture
        if(photo!=null && !tentative && !camera) {
            ScannerImage21(photo,crop,tr("Исходное фото и область сканирования","Original photo and selected scan area"))
            WrapActions {
                Pill(tr("Повернуть на 90°","Rotate 90°")){if(!busy){picture=rotateScanner21(photo,90);crop=ScannerCrop21()}}
                Pill(tr("Убрать фото","Discard photo")){if(!busy){picture=null;read=null;note=null}}
            }
            ScannerCropEditor21(crop){if(!busy)crop=it}
            val isLabel=mode=="LABEL"
            if(isLabel) Txt(tr("Выдели заголовки колонок и строки КБЖУ. Поддерживаются русский и английский.",
                "Keep the column headings and nutrition rows inside the crop. Russian and English are supported."),13,Muted)
            Primary(if(isLabel)tr("Прочитать область","Read selected area")else tr("Считать код","Read barcode"),
                !busy && crop.valid() && (!isLabel || ScannerOcr21.abiSupported())) {
                val region=crop
                if(!busy) scope.launch {
                    busy=true; note=null
                    try {
                        val area=withContext(Dispatchers.Default) { region.extract(photo) }
                        if(isLabel) {
                            val result=ScannerOcr21.read(context,area)
                            if(result==null) { note=unavailable } else { read=result; tentative=true; revision++ }
                        } else {
                            val code=withContext(Dispatchers.Default){ decodeBarcode21(area) }
                            if(code==null)note=noCode
                            else if(gate.accept(code)){picture=null; search(code)}
                        }
                    } catch(e:CancellationException){throw e}
                    catch(_:Exception){note=failed}
                    finally {busy=false}
                }
            }
        }
        if(busy) Txt(tr("Обработка…","Processing…"),14,Muted)
        note?.let {Txt(it,14,Accent)}
    }

    if(external && checked!=null) {
        val code=checked
        Sheet(tr("Открыть Open Food Facts?","Open Open Food Facts?"),{external=false}) {
            Txt(tr("Браузер передаст Open Food Facts только этот код. Фото, дневник и профиль не отправляются.",
                "Your browser sends only this barcode to Open Food Facts, not the photo, diary or profile."),14,Muted)
            PairLine(tr("Код","Barcode"),code.printed)
            Primary(tr("Открыть в браузере","Open in browser"),true){
                val uri=Uri.Builder().scheme("https").authority("world.openfoodfacts.org")
                    .appendPath("product").appendPath(code.printed).build()
                runCatching {context.startActivity(Intent(Intent.ACTION_VIEW,uri))}
                    .onFailure {note=failed}
                external=false
            }
        }
    }

    if(tentative) key(revision) {
        val productCode=checked.takeIf { mode=="BARCODE" }
        ScannerProductReview21(productCode,manualId,picture,read,{if(!busy)tentative=false},busy) { draft ->
            if(!busy && !done) scope.launch {
                busy=true
                try { accept(dao.putScannedFoodIfMissing21(draft)) }
                catch(e:CancellationException){throw e}
                catch(_:Exception){note=failed; tentative=false}
                finally{busy=false}
            }
        }
    }
}

@Composable
private fun ScannerProductReview21(
    code:Barcode21?,manualId:String,photo:Bitmap?,read:LabelRead21?,close:()->Unit,busy:Boolean,save:(FoodProduct20)->Unit,
) {
    val english=LocalEnglish.current
    val columns=read?.columns.orEmpty()
    val starting=columns.singleOrNull()?.basis ?: LabelBasis21.UNKNOWN
    val keys=LabelNutrient21.entries
    fun fieldsFor(index:Int):ArrayList<String> = ArrayList(keys.map { k ->
        columns.getOrNull(index)?.values?.get(k)?.amount?.inputText().orEmpty()
    })
    var selected by rememberSaveable {mutableStateOf(if(columns.size==1)0 else -1)}
    var basisName by rememberSaveable {mutableStateOf(starting.name)}
    var name by rememberSaveable {mutableStateOf("")}
    var edits by rememberSaveable {mutableStateOf(fieldsFor(selected))}
    val basis=LabelBasis21.valueOf(basisName)
    val trimmed=name.trim().takeIf {it.isNotBlank() && it.none(Char::isISOControl)}
    val values=edits.map(Label21::number)
    val bad=edits.indices.any { edits[it].isNotBlank() && (values[it]==null || values[it]!!>50_000.0) }
    val domainBasis=when(basis) {
        LabelBasis21.UNKNOWN->null
        LabelBasis21.PER_100_G->FoodBasis20.PER_100_GRAMS
        LabelBasis21.PER_100_ML->FoodBasis20.PER_100_MILLILITERS
        LabelBasis21.PER_SERVING->FoodBasis20.PER_PORTION
    }
    val labels=listOf(tr("Энергия, ккал","Energy, kcal"),tr("Белки, г","Protein, g"),
        tr("Жиры, г","Fat, g"),tr("Углеводы, г","Carbohydrate, g"))
    Sheet(tr("Проверить продукт","Review product"),close) {
        code?.let{PairLine(tr("Штрихкод","Barcode"),it.printed)}
        photo?.let{ScannerImage21(it,null,tr("Исходное фото этикетки","Original label photo"))}
        if(read!=null) {
            Txt(tr("Распознанный оригинал","Original recognized text"),15,White,true)
            Txt(read.original.take(2000),13,Muted)
            if(columns.size>1) {
                Txt(tr("Выбери одну колонку; значения между ними не смешиваются.",
                    "Select one column; the values are not combined."),14,Muted)
                WrapActions { columns.forEachIndexed { i,c -> Pill(scannerBasis21(c.basis),i==selected) {
                    selected=i; basisName=c.basis.name; edits=fieldsFor(i)
                }}}
            }
        }
        Field(tr("Название продукта","Product name"),name){name=it.take(180)}
        WrapActions { LabelBasis21.entries.filter {it!=LabelBasis21.UNKNOWN}.forEach { b ->
            Pill(scannerBasis21(b),b==basis){
                if(columns.size<=1 || selected>=0) basisName=b.name
            }
        }}
        Txt(tr("Пустое поле = нет данных. Ноль записывается только если он указан. Проверь единицы, колонку и разряд.",
            "Blank means unknown. Zero is recorded only if entered. Check units, column and decimal place."),14,Muted)
        keys.forEachIndexed { i,k ->
            val original=columns.getOrNull(selected)?.values?.get(k)
            Field(labels[i],edits[i],number=true){ s -> edits=ArrayList(edits.toMutableList().also{it[i]=s.take(16)}) }
            if(original?.status==LabelValueStatus21.REVIEW) Txt(tr("Сверь с оригиналом: ","Check original: ")+original.evidence,13,Accent)
            else if(original?.evidence?.isNotBlank()==true) Txt(tr("С этикетки: ","From label: ")+original.evidence,13,Muted)
        }
        if(bad) Txt(tr("Допустимы положительные числа и ноль, с точкой или запятой.",
            "Use nonnegative numbers with a decimal point or comma."),13,Accent)
        Primary(tr("Подтвердить и сохранить продукт","Confirm and save product"),
            !busy && trimmed!=null && domainBasis!=null && !bad && (columns.size<=1 || selected>=0)) {
            if(trimmed!=null && domainBasis!=null && !bad) save(FoodProduct20(
                source=FoodSource20.CUSTOM,sourceId=code?.sourceId ?: manualId,nameEn=trimmed,
                nameRu=trimmed.takeUnless { english }, nutrition=FoodNutrition20(domainBasis,
                    FoodNutrients20(values[0],values[1],values[2],values[3])),
            ))
        }
    }
}

@Composable private fun scannerBasis21(b:LabelBasis21):String = when(b) {
    LabelBasis21.UNKNOWN -> tr("Колонка не определена","Unknown column")
    LabelBasis21.PER_100_G -> tr("На 100 г","Per 100 g")
    LabelBasis21.PER_100_ML -> tr("На 100 мл","Per 100 ml")
    LabelBasis21.PER_SERVING -> tr("На порцию","Per serving")
}

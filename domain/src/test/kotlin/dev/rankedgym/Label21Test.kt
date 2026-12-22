package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class Label21Test {
    private fun item(y:Int,x:Int,t:String,confidence:Double=90.0)=LabelWord21(t,x,y,t.length*8,20,confidence)
    private fun one(y:Int,vararg words:String) = words.mapIndexed { i,w->item(y,i*100,w) }
    private fun read(row:LabelColumn21,n:LabelNutrient21)=row.values.getValue(n)

    @Test fun separatesRussianAndEnglishColumnsAndPreservesUnknownVsZero() {
        val words=listOf(
            item(5,260,"на"),item(5,284,"100"),item(5,312,"г"),
            item(5,480,"per"),item(5,515,"serving"),
            item(35,0,"Энергия"),item(35,267,"420"),item(35,298,"кДж"),item(35,340,"100"),item(35,368,"ккал"),
            item(35,485,"50"),item(35,512,"kcal"),
            item(65,0,"Белки"),item(65,270,"10,2"),item(65,320,"г"),item(65,490,"5.1"),item(65,527,"g"),
            item(95,0,"Жиры"),item(95,270,"0"),item(95,306,"г"),
            item(125,0,"Углеводы"),item(125,490,"3,4"),item(125,525,"g"),
            item(155,0,"of"),item(155,22,"which"),item(155,72,"sugars"),item(155,300,"99"),item(155,330,"g"),
        )
        val scan=Label21.parse(words)
        assertEquals(listOf(LabelBasis21.PER_100_G,LabelBasis21.PER_SERVING),scan.columns.map {it.basis})
        val (mass,serving)=scan.columns
        assertEquals(100.0,read(mass,LabelNutrient21.ENERGY).amount!!,.001)
        assertEquals(50.0,read(serving,LabelNutrient21.ENERGY).amount!!,.001)
        assertEquals(10.2,read(mass,LabelNutrient21.PROTEIN).amount!!,.001)
        assertEquals(5.1,read(serving,LabelNutrient21.PROTEIN).amount!!,.001)
        assertEquals(0.0,read(mass,LabelNutrient21.FAT).amount!!,.001)
        assertEquals(LabelValueStatus21.UNKNOWN,read(serving,LabelNutrient21.FAT).status)
        assertNull(read(mass,LabelNutrient21.CARBOHYDRATE).amount)
        assertEquals(3.4,read(serving,LabelNutrient21.CARBOHYDRATE).amount!!,.001)
        assertTrue(scan.original.contains("кДж"))
    }

    @Test fun preservesSuspiciousDigitsLowConfidenceAndUninterpretedRangesAsReview() {
        val words=one(0,"per","100","ml")+one(25,"Energy","9865","kcal")+
            listOf(item(50,0,"Protein"),item(50,120,"7.9",31.0),item(50,185,"g"))+
            one(75,"Fat","<0,1","g")+one(100,"Carbs","1,245","g")
        val row=Label21.parse(words).columns.single()
        assertEquals(LabelBasis21.PER_100_ML,row.basis)
        for (k in LabelNutrient21.entries) {
            val value=read(row,k)
            assertEquals(LabelValueStatus21.REVIEW,value.status)
            assertNull(value.amount)
            assertTrue(value.evidence.isNotBlank())
        }
    }

    @Test fun convertsExplicitKjAndMgAndDoesNotAssumeAnAbsentBasis() {
        val row=Label21.parse(one(0,"Energy","418.4","kJ")+one(30,"Protein","250","mg")).columns.single()
        assertEquals(LabelBasis21.UNKNOWN,row.basis)
        assertEquals(100.0,read(row,LabelNutrient21.ENERGY).amount!!,.001)
        assertEquals(.25,read(row,LabelNutrient21.PROTEIN).amount!!,.001)
        assertEquals(LabelValueStatus21.UNKNOWN,read(row,LabelNutrient21.CARBOHYDRATE).status)
        assertEquals(1.23,Label21.number("1,23")!!,.0001)
        for(raw in listOf("1.2.3","-3","NaN","1e5","")) assertNull(Label21.number(raw))
    }

    @Test fun percentAndNegativeOCRAreNeverSilentlyInterpretedAsGrams() {
        val row=Label21.parse(one(0,"Protein","20%")+one(30,"Fat","-4","g")).columns.single()
        assertEquals(LabelValueStatus21.REVIEW,read(row,LabelNutrient21.PROTEIN).status)
        assertEquals(LabelValueStatus21.REVIEW,read(row,LabelNutrient21.FAT).status)
    }

    @Test fun tsvRecoveryRejectsInvalidBoxesAndDoesntGuessMacroFromSugar() {
        val t="level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext\n"+
            "5\t1\t1\t1\t1\t1\t0\t15\t45\t20\t93.4\tБелки\n"+
            "5\t1\t1\t1\t1\t2\t100\t15\t40\t20\t89.1\t0,0\n"+
            "5\t1\t1\t1\t1\t3\t143\t15\t20\t20\t88.9\tг\n"+
            "5\t1\t1\t1\t2\t1\t-1\t44\t40\t20\t60\tзапрещено"
        val w=Label21.wordsFromTsv(t)
        assertEquals(3,w.size)
        val row=Label21.parse(w+one(65,"Sugars","90","g")).columns.single()
        assertEquals(0.0,read(row,LabelNutrient21.PROTEIN).amount!!,.001)
        assertNull(read(row,LabelNutrient21.CARBOHYDRATE).amount)
    }
}

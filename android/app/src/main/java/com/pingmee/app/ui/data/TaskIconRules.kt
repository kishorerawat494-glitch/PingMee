package com.pingmee.app.ui.data

import java.text.Normalizer
import java.util.Locale

internal class TaskIconRules(terms:List<Term>){
    data class Term(val key:String,val phrase:String,val language:String)
    private data class Indexed(val key:String,val phrase:String,val language:String,val substring:Boolean,val weight:Int)
    private val candidates=terms.mapNotNull{ term->
        val phrase=normalize(term.phrase)
        val weight=phrase.codePoints().filter{it!=32}.count().toInt()
        if(weight==0)null else Indexed(term.key,phrase,term.language,weight>=2&&cjk.containsMatchIn(phrase),weight)
    }

    fun select(title:String,category:String,eventType:String,language:String):String{
        when(eventType){
            "Birthday"->return "birthday"
            "Anniversary"->return "anniversary"
            ""->Unit
            else->return "event"
        }
        val caption=normalize(title.take(1000))
        if(caption in shopping)return "shopping"
        val words=" $caption "
        val primary=Locale.forLanguageTag(language).language.let{if(it=="in")"id" else it}
        var best:Indexed?=null
        var bestLocale=false
        var bestAt=Int.MAX_VALUE
        for(row in candidates){
            var at=if(row.substring)caption.indexOf(row.phrase) else words.indexOf(" ${row.phrase} ")
            if(at<0&&row.language=="ar"){
                for(prefix in arabicPrefixes){
                    val found=words.indexOf(" $prefix${row.phrase} ")
                    if(found>=0){at=found;break}
                }
            }
            if(at<0)continue
            val local=row.language==primary
            val size=best?.weight ?: -1
            if(row.weight>size||(row.weight==size&&((local&&!bestLocale)||(local==bestLocale&&at<bestAt)))){
                best=row;bestLocale=local;bestAt=at
            }
        }
        return best?.key ?: categories[category] ?: "general-reminder"
    }

    companion object{
        private val latinMarks=Regex("(\\p{IsLatin})\\p{M}+")
        private val arabicMarks=Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
        private val separators=Regex("[^\\p{L}\\p{M}\\p{N}]+")
        private val cjk=Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]")
        private val arabicPrefixes=listOf("و","ب","ل","ف")
        private val categories=mapOf("Work" to "work","Health" to "health","Study" to "study","Bills" to "bills")
        private val shopping=listOf("market","bazaar","bazar","बाज़ार","बाजार","मार्केट").map(::normalize).toSet()

        private fun normalize(s:String):String{
            val decomposed=Normalizer.normalize(Normalizer.normalize(s,Normalizer.Form.NFKC)
                .lowercase(Locale.ROOT),Normalizer.Form.NFD)
            return Normalizer.normalize(latinMarks.replace(decomposed){it.groupValues[1]},Normalizer.Form.NFC)
                .replace('أ','ا').replace('إ','ا').replace('آ','ا').replace('ٱ','ا').replace('ى','ي').replace('ё','е')
                .replace(arabicMarks,"").replace(separators," ").trim()
        }

    }
}

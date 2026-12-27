package com.celinium.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable internal fun PairPanels(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (screen.width>=1020) Row(Modifier.fillMaxWidth(),horizontalArrangement=gap) {
        first(Modifier.weight(1f)); second(Modifier.weight(1f))
    } else Column(Modifier.fillMaxWidth(),verticalArrangement=gap) {
        first(Modifier.fillMaxWidth()); second(Modifier.fillMaxWidth())
    }
}

@Composable private fun Metrics(m: StudyModel, completion: Boolean=false) {
    val count = m.round?.done?.size?.takeIf { completion && it>0 }
    val phone=screen.phone
    Row(Modifier.fillMaxWidth(),horizontalArrangement=if (phone) Arrangement.spacedBy(4.dp) else gap) {
        @Composable fun RowScope.metric(title:String,n:Int,icon:String,bg:Color,fg:Color) {
            Row(Modifier.weight(1f).background(bg,RoundedCornerShape(if (phone) 20.dp else 24.dp))
                .padding(horizontal=if (phone) 10.dp else 22.dp,vertical=if (phone) 14.dp else 24.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement=gap) {
                    Label(title,if (screen.tiny) 11 else if (phone) 13 else 16,520,fg,lines=1)
                    Label(n.toString(),if (phone) (34-(n.toString().length-3).coerceAtLeast(0)*4).coerceAtLeast(16) else 46,760,fg,lines=1,height=1.1f)
                }
                if (screen.width>=1020) Badge(icon,64,fg,bg)
            }
        }
        metric(if (count==null) "题库总数" else "本轮完成",count?:m.stats.total,if (count==null) "cards" else "check",palette.purple,palette.onPurple)
        if (!completion) metric("今日到期",m.stats.due,"clock",palette.pink,palette.onPink)
        metric("今日已复习",m.stats.studied,if (completion) "star" else "check",palette.blue,palette.onBlue)
        if (completion) metric("当前到期",m.stats.due,"clock",palette.pink,palette.onPink)
    }
}

@Composable internal fun Completed(m:StudyModel) {
    val stats=m.stats
    val title=when { stats.total==0 -> "还没有题图"; m.round?.finished==true -> "这一轮，收工！"; stats.studied>0 -> "今日已完成"; else -> "今天没有到期题" }
    val summary=when {
        stats.total==0 -> "导入一张题图，就可以开始复习。"
        stats.due>0 -> "还有 "+stats.due+" 张题图到期，可以再练一轮。"
        stats.next!=null -> "下次复习在 "+stats.next.longDate()+"。"
        else -> "题库里的错题都已安排好复习时间。"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=gap) {
        PairPanels({ mod ->
            Panel(mod,if (screen.tiny) 16 else if (screen.phone) 24 else 36) {
                Label("今日复习",16,520,palette.muted)
                Spacer(Modifier.height(12.dp)); Heading(title,if (screen.phone) 34 else 48,780)
                Spacer(Modifier.height(14.dp)); Label(summary,if (screen.phone) 16 else 18,color=palette.muted)
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement=gap) {
                    if (stats.due>0) Action("再练一轮",if (screen.phone) null else "refresh",onClick=m::start) else ImportAction(m,icon=!screen.phone)
                    Action("查看题库",if (screen.phone) null else "forward",Kind.OUTLINE,trailing=true) { m.go(Page.LIBRARY) }
                }
            }
        },{ mod -> FinishArt(mod.height(if (screen.phone) (screen.height * .28f).coerceIn(140f,260f).dp else 310.dp).clip(corner)) })
        Metrics(m,true)
    }
}

@Composable internal fun StatsPage(m:StudyModel) {
    val stats=m.stats
    val max=stats.upcoming.maxOf { it.second }.coerceAtLeast(1)
    val week=remember { DateTimeFormatter.ofPattern("EEE",Locale.CHINA) }
    val date=remember { DateTimeFormatter.ofPattern("MM/dd",Locale.CHINA) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=gap) {
        PageHeader(m); Metrics(m)
        PairPanels({ mod ->
            Panel(mod) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    Subheading("未来 7 天");Label("共 "+stats.upcoming.sumOf { it.second }+" 张到期",14,color=palette.muted)
                }
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth().height(if (screen.phone) 245.dp else 310.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    stats.upcoming.forEachIndexed { index,(day,count) ->
                        val play=LocalMotion.current
                        val progress=remember { Animatable(if (play) 0f else 1f) }
                        LaunchedEffect(play) { if (play) progress.animateTo(1f,tween(520,index*40,curve)) else progress.snapTo(1f) }
                        Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription=day.toString()+" 到期 "+count+" 张" },horizontalAlignment=Alignment.CenterHorizontally) {
                            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.BottomCenter) {
                                Box(Modifier.fillMaxWidth().fillMaxHeight(.85f).background(palette.high,pill))
                                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                    Label(count.toString(),15,650,lines=1)
                                    Spacer(Modifier.height(4.dp))
                                    val bar=if (count==0) Modifier.height(5.dp) else Modifier.fillMaxHeight(.85f*progress.value*(count.toFloat()/max).coerceAtLeast(.04f))
                                    Box(bar.fillMaxWidth().background(if (count==0) palette.divider else palette.primary,pill))
                                }
                            }
                            Spacer(Modifier.height(12.dp)); Label(if (index==0) "明天" else day.format(week),12,560,lines=1)
                            Label(day.format(date),if (screen.tiny) 10 else 12,color=palette.muted,lines=1)
                        }
                    }
                }
            }
        },{ mod ->
            Panel(mod) {
                Subheading("常忘的题");Spacer(Modifier.height(8.dp));Label("按「忘了」的累计次数排序，最多显示 5 张。",14,color=palette.muted)
                Spacer(Modifier.height(16.dp))
                if (stats.hardest.isEmpty()) Column(Modifier.fillMaxWidth().padding(vertical=32.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=gap) {
                    Badge("star",68,palette.purple,palette.onPurple);Label("还没有遗忘记录",18,600);Label("评为「忘了」的题会出现在这里。",14,color=palette.muted)
                }
                stats.hardest.forEachIndexed { i,card ->
                    val top=if (i==0) 20.dp else 5.dp
                    val bottom=if (i==stats.hardest.lastIndex) 20.dp else 5.dp
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(top,top,bottom,bottom)).background(palette.high)
                        .clickable(role=Role.Button) { m.preview=Preview(card) }.padding(12.dp),horizontalArrangement=gap,verticalAlignment=Alignment.CenterVertically) {
                        Label((i+1).toString(),15,580);Thumbnail(m,card,Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)))
                        Column(Modifier.weight(1f)) { Label(card.label,16,600,lines=1);Label("到期 "+card.progress.due,13,color=palette.muted,lines=1) }
                        Label(card.progress.lapses.toString()+" 次",14,600,palette.onPink,Modifier.background(palette.pink,pill).padding(10.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                }
            }
        })
    }
}

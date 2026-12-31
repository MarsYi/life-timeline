package com.chenghuang.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.components.ErrorBanner
import com.chenghuang.ui.components.LtCard
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtFaint
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted

private val EXAMPLES = listOf(
    "今天换了净水器滤芯，型号 RO-400，花了 268 元",
    "昨天去补牙了，顺便洗了牙",
    "上个月给汽车做了保养，换了机油和机滤",
    "明年 3 月 15 日车险到期，提前 15 天提醒",
)

@Composable
fun AiRecordScreen(
    vm: AiRecordViewModel,
    configured: Boolean,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onParsed: (AiEventDraft) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.reset() }
    BackHandler(enabled = !state.loading) { onDismiss() }

    Surface(modifier = Modifier.fillMaxSize(), color = LtBg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { if (!state.loading) onDismiss() },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = LtInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Text(
                    text = "AI 一键记录",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LtInk,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (!configured) {
                    LtCard {
                        Text("还没有配置 AI 接口", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = LtInk)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "支持任意 OpenAI 兼容接口。请先在设置中填写 Base URL、API Key 和模型名称。",
                            fontSize = 12.sp,
                            color = LtMuted,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(9.dp))
                        Button(
                            onClick = onOpenSettings,
                            shape = ControlShape,
                            colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                        ) {
                            Text("去设置配置", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                LtCard {
                    Text("用一句话描述这件事", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = LtMuted)
                    Spacer(Modifier.height(6.dp))
                    CompactTextField(
                        value = state.input,
                        onValueChange = vm::onInputChange,
                        placeholder = "例如：今天换了净水器滤芯，型号 RO-400，花了 268 元",
                        singleLine = false,
                        minLines = 4,
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                        height = 108,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("试试这些例子", fontSize = 11.5.sp, color = LtFaint)
                    Spacer(Modifier.height(5.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EXAMPLES.forEach { example ->
                            Text(
                                text = example,
                                fontSize = 11.5.sp,
                                color = LtInk2,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(LtBg)
                                    .border(1.dp, LtLine, RoundedCornerShape(50))
                                    .clickable(enabled = !state.loading) { vm.onInputChange(example) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    Text(
                        "AI 会识别事件类型、标题、分类、日期、重复规则和备注，并先填入表单，由你确认或修改后再保存。",
                        fontSize = 11.5.sp,
                        color = LtFaint,
                        lineHeight = 16.sp,
                    )
                }

                val error = state.error
                if (!error.isNullOrBlank()) {
                    ErrorBanner(text = error)
                }

                Button(
                    onClick = { vm.parse(onParsed) },
                    enabled = configured && !state.loading && state.input.isNotBlank(),
                    shape = ControlShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("AI 识别中…", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    } else {
                        Text("AI 识别并填入表单", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Text(
                    "句子内容会发送至你在设置中配置的模型接口；API Key 仅保存在本机。",
                    fontSize = 11.sp,
                    color = LtFaint,
                    lineHeight = 15.sp,
                )
            }
        }
    }
}

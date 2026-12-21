<script setup lang="ts">
import { NConfigProvider, NDialogProvider, NMessageProvider, zhCN, dateZhCN, type GlobalThemeOverrides } from 'naive-ui'
import AppShell from './AppShell.vue'

const fontFamily =
  "-apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'HarmonyOS Sans SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif"

const themeOverrides: GlobalThemeOverrides = {
  common: {
    primaryColor: '#B4532F',
    primaryColorHover: '#9E4627',
    primaryColorPressed: '#873A20',
    primaryColorSuppl: '#9E4627',
    infoColor: '#B4532F',
    infoColorHover: '#9E4627',
    infoColorPressed: '#873A20',
    infoColorSuppl: '#9E4627',
    successColor: '#4F7A58',
    successColorHover: '#446B4C',
    successColorPressed: '#395C40',
    successColorSuppl: '#446B4C',
    warningColor: '#A76A1C',
    warningColorHover: '#905A16',
    warningColorPressed: '#794A11',
    warningColorSuppl: '#905A16',
    errorColor: '#C4473C',
    errorColorHover: '#AD3C32',
    errorColorPressed: '#963229',
    errorColorSuppl: '#AD3C32',
    textColorBase: '#2B2118',
    textColor1: '#2B2118',
    textColor2: '#4C3F33',
    textColor3: '#7C6F61',
    placeholderColor: '#A39888',
    borderColor: '#E7DCCB',
    dividerColor: '#EEE4D5',
    cardColor: '#FFFDF8',
    modalColor: '#FFFDF8',
    popoverColor: '#FFFDF8',
    inputColor: '#FFFDF8',
    bodyColor: '#F5EFE5',
    hoverColor: '#F3E9DA',
    borderRadius: '10px',
    borderRadiusSmall: '8px',
    fontFamily,
  },
  Button: {
    fontWeight: '500',
    fontWeightStrong: '500',
    borderRadiusMedium: '9px',
    borderRadiusSmall: '7px',
  },
  Input: {
    borderRadius: '9px',
    border: '1px solid #E2D5C2',
    borderHover: '1px solid #CDBBA3',
    borderFocus: '1px solid #B4532F',
    boxShadowFocus: '0 0 0 2px rgba(180, 83, 47, 0.16)',
  },
  Drawer: {
    borderRadius: '16px',
    headerPadding: '20px 24px 14px 24px',
    bodyPadding: '8px 24px 24px 24px',
    footerPadding: '14px 24px 18px 24px',
  },
  Modal: {
    borderRadius: '16px',
  },
  Card: {
    borderRadius: '14px',
  },
  Dialog: {
    borderRadius: '14px',
  },
  Message: {
    borderRadius: '10px',
  },
  Tag: {
    borderRadius: '999px',
  },
}
</script>

<template>
  <n-config-provider :theme-overrides="themeOverrides" :locale="zhCN" :date-locale="dateZhCN">
    <n-message-provider :max="3" placement="top">
      <n-dialog-provider>
        <AppShell />
      </n-dialog-provider>
    </n-message-provider>
  </n-config-provider>
</template>

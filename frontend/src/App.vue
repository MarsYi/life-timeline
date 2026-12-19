<script setup lang="ts">
import { NConfigProvider, NDialogProvider, NMessageProvider, zhCN, dateZhCN, type GlobalThemeOverrides } from 'naive-ui'
import AppShell from './AppShell.vue'

const fontFamily =
  "-apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'HarmonyOS Sans SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif"

const themeOverrides: GlobalThemeOverrides = {
  common: {
    primaryColor: '#2C5FE8',
    primaryColorHover: '#244FCB',
    primaryColorPressed: '#1D42AE',
    primaryColorSuppl: '#244FCB',
    infoColor: '#2C5FE8',
    infoColorHover: '#244FCB',
    infoColorPressed: '#1D42AE',
    infoColorSuppl: '#244FCB',
    successColor: '#12805C',
    successColorHover: '#0F6E4F',
    successColorPressed: '#0C5C42',
    successColorSuppl: '#0F6E4F',
    warningColor: '#B26A00',
    warningColorHover: '#9A5B00',
    warningColorPressed: '#814C00',
    warningColorSuppl: '#9A5B00',
    errorColor: '#E5484D',
    errorColorHover: '#CE3D42',
    errorColorPressed: '#B53338',
    errorColorSuppl: '#CE3D42',
    textColorBase: '#17181A',
    textColor1: '#17181A',
    textColor2: '#35393F',
    textColor3: '#6B7078',
    placeholderColor: '#9AA0A8',
    borderColor: '#E6E6E2',
    dividerColor: '#EDEDEA',
    cardColor: '#FFFFFF',
    modalColor: '#FFFFFF',
    popoverColor: '#FFFFFF',
    inputColor: '#FFFFFF',
    bodyColor: '#F7F7F5',
    hoverColor: '#F3F3F0',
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
    border: '1px solid #E2E3DE',
    borderHover: '1px solid #C9CBC4',
    borderFocus: '1px solid #2C5FE8',
    boxShadowFocus: '0 0 0 2px rgba(44, 95, 232, 0.14)',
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

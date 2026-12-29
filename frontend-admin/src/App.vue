<script setup lang="ts">
import { RouterView } from 'vue-router'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import appleTheme from './theme/appleTheme'
</script>

<template>
  <a-config-provider :locale="zhCN" :theme="appleTheme">
    <RouterView />
  </a-config-provider>
</template>

<script setup lang="ts">
import { RouterView } from 'vue-router'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import elementZhCn from 'element-plus/es/locale/lang/zh-cn'
import appleTheme from './theme/appleTheme'
</script>

<template>
  <el-config-provider :locale="elementZhCn">
    <a-config-provider :locale="zhCN" :theme="appleTheme">
      <RouterView />
    </a-config-provider>
  </el-config-provider>
</template>

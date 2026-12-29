<script setup lang="ts">
import { RouterView } from 'vue-router'
import elementZhCn from 'element-plus/es/locale/lang/zh-cn'
</script>

<template>
  <el-config-provider :locale="elementZhCn">
    <RouterView />
  </el-config-provider>
</template>

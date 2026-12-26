<script setup lang="ts">
import { onMounted } from 'vue'
import { storeToRefs } from 'pinia'
import { useDistributorStore } from '@/stores/distributor'

const store = useDistributorStore()
const { profile, loading, errorMessage } = storeToRefs(store)

onMounted(() => {
  void store.loadProfile()
})
</script>

<template>
  <view class="page">
    <view class="header">
      <text class="title">分销商工作台</text>
      <text class="subtitle">uni-app + Vue 3 + Wot Design Uni</text>
    </view>

    <view class="card">
      <wd-cell-group border>
        <wd-cell title="当前状态" :value="loading ? '加载中' : '骨架已就绪'" />
        <wd-cell title="昵称" :value="profile?.nickname ?? '待后端返回'" />
        <wd-cell title="等级" :value="profile?.tierName ?? '待后端返回'" />
      </wd-cell-group>
    </view>

    <view v-if="errorMessage" class="tip">
      <text>{{ errorMessage }}（后端未启动时属正常现象）</text>
    </view>

    <view class="card">
      <wd-button type="primary" block @click="store.loadProfile()">刷新分销商信息</wd-button>
    </view>
  </view>
</template>

<style scoped>
.page {
  padding: 24rpx;
}

.header {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  margin-bottom: 24rpx;
}

.title {
  font-size: 40rpx;
  font-weight: 600;
}

.subtitle {
  font-size: 24rpx;
  color: #8c8c8c;
}

.card {
  margin-bottom: 24rpx;
}

.tip {
  padding: 16rpx;
  margin-bottom: 24rpx;
  font-size: 24rpx;
  color: #b45309;
  background: #fffbeb;
  border-radius: 12rpx;
}
</style>

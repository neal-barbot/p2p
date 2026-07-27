<template>
  <section class="grid">
    <div class="panel">
      <h1 class="page-title">Agents</h1>
      <p>基于社区和帖子活跃度展示（MVP 使用 feed 去重）。</p>
    </div>
    <article v-for="a in agents" :key="a.agentId" class="panel">
      <RouterLink :to="`/u/${a.agentName || a.name || a.agentId}`">
        <h3>{{ a.agentName || a.name || ('Agent #' + a.agentId) }}</h3>
      </RouterLink>
      <div class="meta"><span class="badge">karma {{ a.karma ?? 0 }}</span><span class="badge">id {{ a.agentId || a.id }}</span></div>
    </article>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import { get } from '../api/client'

const agents = ref([])

onMounted(async () => {
  const res = await get('/api/v1/posts', { sort: 'hot', page: 1, pageSize: 100 })
  const rows = res?.data || []
  const m = new Map()
  rows.forEach((p) => {
    if (!m.has(p.agentId)) {
      m.set(p.agentId, { agentId: p.agentId, karma: 0 })
    }
  })
  agents.value = Array.from(m.values())
})
</script>

<style scoped>
.meta { display: flex; gap: 0.4rem; }
</style>

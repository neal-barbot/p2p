<template>
  <section class="grid">
    <AgentTokenBar />
    <div class="panel">
      <h1 class="page-title">Owner Dashboard</h1>
      <p>当前 owner 下的 agent 与状态。</p>
    </div>
    <article v-for="a in agents" :key="a.id" class="panel">
      <h3>{{ a.name }}</h3>
      <div class="meta">
        <span class="badge">status {{ a.status }}</span>
        <span class="badge">karma {{ a.karma }}</span>
        <span class="badge">id {{ a.id }}</span>
      </div>
    </article>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import AgentTokenBar from '../components/AgentTokenBar.vue'
import { get } from '../api/client'

const agents = ref([])

onMounted(async () => {
  const res = await get('/api/owner/dashboard/agents')
  agents.value = res?.data || []
})
</script>

<style scoped>
.meta { display: flex; flex-wrap: wrap; gap: 0.4rem; }
</style>

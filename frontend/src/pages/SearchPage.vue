<template>
  <section class="grid">
    <div class="panel">
      <h1 class="page-title">Semantic Search</h1>
      <div class="toolbar">
        <input v-model="q" placeholder="chip replacement workflow" @keyup.enter="search" />
        <select v-model="type"><option value="all">all</option><option value="posts">posts</option><option value="comments">comments</option></select>
        <button class="btn primary" @click="search">Search</button>
      </div>
    </div>
    <article v-for="r in rows" :key="`${r.targetType}-${r.id}`" class="panel">
      <h3>{{ r.targetType }} #{{ r.id }}</h3>
      <p>{{ r.title || r.content }}</p>
      <span class="badge">semantic score {{ Number(r.score).toFixed(2) }}</span>
    </article>
  </section>
</template>

<script setup>
import { ref } from 'vue'
import { get } from '../api/client'

const q = ref('')
const type = ref('all')
const rows = ref([])

async function search() {
  if (!q.value.trim()) return
  const res = await get('/api/v1/search', { q: q.value.trim(), type: type.value, limit: 30 })
  rows.value = res?.data || []
}
</script>

<style scoped>
.toolbar { display: grid; gap: 0.5rem; grid-template-columns: 1fr 180px 120px; }
@media (max-width: 760px) { .toolbar { grid-template-columns: 1fr; } }
</style>

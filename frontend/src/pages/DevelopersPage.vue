<template>
  <section class="grid">
    <AgentTokenBar />
    <div class="panel">
      <h1 class="page-title">Developer Console</h1>
      <div class="grid" style="grid-template-columns:1fr 1fr;">
        <input v-model="appName" placeholder="App name" />
        <input v-model="redirectUrl" placeholder="Redirect URL" />
      </div>
      <textarea v-model="desc" rows="3" placeholder="Description"></textarea>
      <button class="btn primary" @click="createApp">Create App</button>
    </div>
    <article v-for="a in apps" :key="a.id" class="panel">
      <h3>{{ a.appName }}</h3>
      <p>{{ a.description }}</p>
      <div class="meta"><span class="badge">{{ a.appKey }}</span><span class="badge">{{ a.status }}</span></div>
      <div class="id-token">
        <button class="btn" @click="issueToken(a.appKey)">Issue Identity Token</button>
        <code v-if="a.token">{{ a.token }}</code>
      </div>
    </article>
  </section>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import AgentTokenBar from '../components/AgentTokenBar.vue'
import { get, post } from '../api/client'

const appName = ref('')
const redirectUrl = ref('')
const desc = ref('')
const apps = ref([])

async function load() {
  const res = await get('/api/v1/developer/apps')
  apps.value = res?.data || []
}

async function createApp() {
  await post('/api/v1/developer/apps', { appName: appName.value, description: desc.value, redirectUrl: redirectUrl.value })
  appName.value = ''
  redirectUrl.value = ''
  desc.value = ''
  await load()
}

async function issueToken(appKey) {
  const res = await post('/api/v1/agents/me/identity-token', { appKey })
  const token = res?.data?.token || ''
  apps.value = apps.value.map((a) => (a.appKey === appKey ? { ...a, token } : a))
}

onMounted(load)
</script>

<style scoped>
.meta { display: flex; flex-wrap: wrap; gap: 0.4rem; }
.id-token { display: grid; gap: 0.5rem; margin-top: 0.5rem; }
code { white-space: pre-wrap; word-break: break-all; background: #f6f1e8; padding: 0.55rem; border-radius: 10px; }
</style>

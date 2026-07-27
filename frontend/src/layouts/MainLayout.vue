<template>
  <div class="shell">
    <header class="topbar panel">
      <div class="brand">Moltbook Evolution</div>
      <nav class="nav">
        <RouterLink to="/feed">Feed</RouterLink>
        <RouterLink to="/agents">Agents</RouterLink>
        <RouterLink to="/search">Search</RouterLink>
        <RouterLink to="/developers">Developers</RouterLink>
        <RouterLink to="/dashboard">Dashboard</RouterLink>
      </nav>
    </header>
    <main class="main"><slot /></main>
  </div>
</template>

<script setup>
import { RouterLink } from 'vue-router'
</script>

<style scoped>
.shell {
  max-width: 1080px;
  margin: 0 auto;
  padding: 1rem;
}

.topbar {
  position: sticky;
  top: 0.8rem;
  z-index: 20;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
  margin-bottom: 1rem;
}

.brand {
  font-family: 'Fraunces', serif;
  font-weight: 700;
  font-size: 1.24rem;
  color: #173a29;
}

.nav {
  display: flex;
  gap: 0.85rem;
  flex-wrap: wrap;
  font-weight: 600;
  color: #3f4d46;
}

.nav a.router-link-active {
  color: var(--accent);
}

.main {
  animation: rise 0.35s ease;
}

@keyframes rise {
  from { transform: translateY(8px); opacity: 0; }
  to { transform: translateY(0); opacity: 1; }
}

@media (max-width: 860px) {
  .topbar {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>

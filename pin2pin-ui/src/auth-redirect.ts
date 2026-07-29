/** Redirect to the site login page when an API call reports authentication failure. */
export function redirectToLoginIfUnauthorized(response: Response): boolean {
  if (response.status !== 401) {
    return false;
  }
  const redirectUrl = `${window.location.pathname}${window.location.search}`;
  const target = `/login?redirect_url=${encodeURIComponent(redirectUrl)}`;
  if (window.location.pathname !== "/login") {
    window.location.assign(target);
  }
  return true;
}

export async function logoutAndRedirect(): Promise<void> {
  try {
    await fetch("/api/admin/authentication", {
      method: "DELETE",
      credentials: "same-origin",
    });
  } catch {
    // Session may already be gone; still send the user to login.
  }
  window.location.assign("/login");
}

<script lang="ts">
	import { onDestroy } from 'svelte';
	import { invalidateAll } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { navigating, page } from '$app/state';
	import { api, apiDocumentationHref, logIn, logOut, unauthorizedGate } from '#lib/app.ts';
	import NewTabNotice from '#lib/components/NewTabNotice.svelte';
	import SessionRenewalDialog from '#lib/components/SessionRenewalDialog.svelte';
	import { spaVersion } from '#lib/version.ts';
	import type { LayoutProps } from './$types';

	let { data, children }: LayoutProps = $props();

	// Quick navigations show nothing; a slow one (cold start of the backend) is shown and announced.
	const LOADING_INDICATOR_DELAY_MS = 300;
	let loading = $state(false);

	$effect(() => {
		if (navigating.to === null) {
			loading = false;
			return;
		}
		const timeout = setTimeout(() => (loading = true), LOADING_INDICATOR_DELAY_MS);
		return () => clearTimeout(timeout);
	});

	// Not awaited by the layout load: the footer must not delay or break the page.
	const serverVersion = api.getServerVersion().catch(() => null);

	const navigationLinks = [
		{ href: resolve('/(app)/podcasts'), label: 'Podcasts' },
		{ href: resolve('/(app)/admin-users'), label: 'Administrateurs' }
	];

	function isCurrentSection(href: string): boolean {
		return page.url.pathname === href || page.url.pathname.startsWith(`${href}/`);
	}

	// Follows the layout data (read from the store at each navigation) and a renewal made in place.
	let session = $derived(data.session);

	// A 401 received while the renewal dialog is open must not take the user away from it. If the
	// session was renewed, the data those requests failed to load is loaded again; if not, the
	// 401 ends the session as usual.
	function sessionDialogClosed(renewed: boolean): void {
		const unauthorized = unauthorizedGate.release();
		if (unauthorized && renewed) {
			void invalidateAll();
		} else if (unauthorized) {
			void logOut({ expired: true });
		}
	}

	function leave(): void {
		unauthorizedGate.release();
		void logOut();
	}

	// Leaving the layout (logout) must not leave the deferral on for the next session.
	onDestroy(() => unauthorizedGate.release());

	async function renewSession(password: string): Promise<void> {
		session = await logIn(session.username, password);
	}
</script>

<a class="skip-link" href="#main-content">Aller au contenu</a>
<div class={['loading-bar', { visible: loading }]} aria-hidden="true"></div>
<p class="visually-hidden" role="status">{loading ? 'Chargement…' : ''}</p>
<header>
	<div class="header-content">
		<a class="brand" href={resolve('/(app)/podcasts')}>Bergacast</a>
		<nav aria-label="Navigation principale">
			<ul>
				{#each navigationLinks as link (link.href)}
					<li>
						<a href={link.href} aria-current={isCurrentSection(link.href) ? 'page' : undefined}>
							{link.label}
						</a>
					</li>
				{/each}
				<li>
					<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- served by the backend, outside the SPA -->
					<a href={apiDocumentationHref} target="_blank" rel="noopener">
						Documentation API <NewTabNotice />
					</a>
				</li>
			</ul>
		</nav>
		<div class="user">
			<span class="muted">{session.username}</span>
			<button type="button" class="secondary" onclick={() => logOut()}>Se déconnecter</button>
		</div>
	</div>
</header>

<main id="main-content" aria-busy={loading ? 'true' : undefined}>
	{@render children()}
</main>

<SessionRenewalDialog
	{session}
	onRenew={renewSession}
	onLogOut={leave}
	onopen={() => unauthorizedGate.hold()}
	onclose={sessionDialogClosed}
/>

<footer class="muted">
	Interface {spaVersion} · Serveur
	{#await serverVersion}
		…
	{:then version}
		{version ?? 'indisponible'}
	{/await}
</footer>

<style>
	header {
		background: var(--color-surface);
		border-bottom: 1px solid var(--color-border);
	}

	.header-content,
	main,
	footer {
		max-width: var(--content-width);
		margin: 0 auto;
		padding: var(--space-m);
	}

	.header-content {
		display: flex;
		flex-wrap: wrap;
		gap: var(--space-m);
		align-items: center;
		justify-content: space-between;
	}

	.brand {
		font-size: 1.25rem;
		font-weight: 700;
		text-decoration: none;
		color: var(--color-text);
	}

	nav ul {
		display: flex;
		flex-wrap: wrap;
		gap: var(--space-m);
		margin: 0;
		padding: 0;
		list-style: none;
	}

	nav a[aria-current='page'] {
		font-weight: 700;
		text-decoration-thickness: 3px;
	}

	.user {
		display: flex;
		gap: var(--space-s);
		align-items: center;
	}

	footer {
		font-size: 0.875rem;
	}

	.loading-bar {
		position: fixed;
		inset: 0 0 auto;
		height: 4px;
		background: var(--color-primary);
		transform-origin: left;
		transform: scaleX(0);
		opacity: 0;
	}

	.loading-bar.visible {
		opacity: 1;
		animation: loading 2s ease-out infinite;
	}

	@keyframes loading {
		from {
			transform: scaleX(0);
		}

		to {
			transform: scaleX(0.9);
		}
	}

	@media (prefers-reduced-motion: reduce) {
		.loading-bar.visible {
			animation: none;
			transform: scaleX(1);
		}
	}

	.skip-link {
		position: absolute;
		left: var(--space-s);
		top: -3rem;
	}

	.skip-link:focus {
		top: var(--space-s);
	}
</style>

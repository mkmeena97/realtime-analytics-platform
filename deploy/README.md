# Publishing the platform

Two ways, both free:

- **From your own Windows PC through a Cloudflare Tunnel** (below): no account, card, router or
  firewall changes. Online while the PC is on; the address changes each time you start it.
- **On a cloud server** (further down): always online, with a fixed address.

## From your own PC (Cloudflare Tunnel)

Needs Docker Desktop running and a filled-in `.env` (the same one `dev-start.bat` uses).

1. If the platform is running from `dev-start.bat`, stop it with `dev-stop.bat` (both use the same ports).
2. Double-click **`start-public.bat`**. It installs `cloudflared` the first time (with winget), opens a
   tunnel, starts everything in Docker with the tunnel's address, and opens the site. The first start
   builds all images and takes 10-20 minutes; later starts take about two.
3. Share the `https://....trycloudflare.com` address it prints. Sign in with your usual users.
4. Stop with **`stop-public.bat`**. Data stays: the same databases and data files as `dev-start.bat`.

How it works: `cloudflared` keeps an outgoing connection to Cloudflare, which gives a random
https address and forwards visitors through that connection to `http://localhost:3000` on this PC.
There, Nginx serves the app, passes `/api` to the API Gateway and Keycloak's login pages
(`/realms`, `/resources`) to Keycloak. `deploy/docker-compose.public.yml` gives Keycloak, the
gateway and the services the tunnel's address, so logins, cookies, live updates and email links use it.

Good to know:

- Keep the PC awake (Settings → System → Power → sleep: Never when plugged in). If it sleeps, the
  site is offline until it wakes up; after a restart, run `start-public.bat` again (new address).
- Quick tunnels are meant for testing and demos and have no uptime guarantee. For a fixed address,
  add a domain to a free Cloudflare account and use a named tunnel instead.
- Keycloak's admin console, Grafana and Mailpit stay on this PC only (localhost:8180, 3001, 8025).

# Deploying on a free server (Oracle Cloud)

The whole platform runs on one server with Docker Compose. Oracle Cloud's **Always Free** tier has
an Arm server with 4 CPUs and 24 GB of memory, enough for everything here, at no cost. Any other
Ubuntu server with 8 GB or more works the same way, from step 3.

```
Internet ──443──► Caddy (HTTPS) ──► /realms, /resources ──► Keycloak (login)
                                └─► everything else ─────► Nginx (app) ──► /api ──► API Gateway ──► services
```

Only Caddy is reachable from the internet. Without a domain, the address is a free
`<your-ip-with-dashes>.sslip.io` name, and Caddy gets a real HTTPS certificate for it.

## 1. Create the server (Oracle Cloud console)

1. Sign up at <https://www.oracle.com/cloud/free/> (a card is needed to verify you; Always Free
   resources are not charged). Pick a home region close to you, e.g. **India West (Mumbai)**.
2. **Compute → Instances → Create instance**
   - Image: **Canonical Ubuntu 24.04**
   - Shape: **Ampere → VM.Standard.A1.Flex**, **4 OCPUs, 24 GB memory** (the Always Free maximum)
   - Networking: keep the new virtual cloud network and **assign a public IPv4 address**
   - SSH keys: **Generate a key pair** and download the private key (or paste your own public key)
   - Boot volume: 100 GB is fine (200 GB in total is free)

   If it says "Out of capacity", try another availability domain or again later.
3. Note the instance's **public IP address**.
4. Open the web ports: **Networking → Virtual cloud networks → your network → Security Lists →
   Default Security List → Add Ingress Rules**, source `0.0.0.0/0`, TCP, destination ports **80** and
   **443** (and UDP 443 for HTTP/3, optional).

## 2. Connect to the server

From PowerShell on your computer (use the key you downloaded):

```powershell
ssh -i C:\path\to\ssh-key.key ubuntu@<public-ip>
```

## 3. Prepare the server and get the code

```bash
sudo apt-get update && sudo apt-get install -y git
# A read-only key for this repository only
ssh-keygen -t ed25519 -f ~/.ssh/github_deploy -N "" -C "analytics server"
cat ~/.ssh/github_deploy.pub
```

On GitHub: repository **Settings → Deploy keys → Add deploy key**, paste the key, leave
"Allow write access" off. Then on the server:

```bash
cat >> ~/.ssh/config <<'CFG'
Host github.com
  IdentityFile ~/.ssh/github_deploy
CFG
git clone git@github.com:mkmeena97/realtime-analytics-platform.git
cd realtime-analytics-platform
bash deploy/server-setup.sh      # installs Docker, opens ports 80/443 in the server's firewall
exit                             # log out and back in so docker works without sudo
```

## 4. Settings and first start

```bash
ssh -i C:\path\to\ssh-key.key ubuntu@<public-ip>
cd realtime-analytics-platform
bash deploy/make-env.sh you@example.com   # writes .env with random passwords; shows the first login
bash deploy/deploy.sh                     # builds and starts everything (first time: 10-20 minutes)
```

`make-env.sh` prints the address (`https://<ip-with-dashes>.sslip.io`), the Admin email and a
temporary password. Open the address, sign in, and choose a new password.

Check progress with:

```bash
docker compose -f docker-compose.yml -f deploy/docker-compose.prod.yml --profile app ps
docker compose -f docker-compose.yml -f deploy/docker-compose.prod.yml --profile app logs -f caddy keycloak api-gateway
```

## Updating

After new commits are pushed to GitHub:

```bash
cd realtime-analytics-platform && bash deploy/deploy.sh
```

## Admin tools (through an SSH tunnel)

Keycloak's admin console, Grafana and the Mailpit inbox are not on the internet. Open a tunnel from
your computer, then use them at localhost:

```powershell
ssh -i C:\path\to\ssh-key.key -L 8180:localhost:8180 -L 3001:localhost:3001 -L 8025:localhost:8025 ubuntu@<public-ip>
```

| Tool | Address | Login |
|---|---|---|
| Keycloak admin (users, roles) | <http://localhost:8180/admin> | `kcadmin` and `KEYCLOAK_ADMIN_PASSWORD` from the server's `.env` |
| Grafana (logs, traces, metrics) | <http://localhost:3001> | `admin` and `GRAFANA_ADMIN_PASSWORD` |
| Mailpit (emails, until real SMTP is set) | <http://localhost:8025> | none |

## Email

Alerts and reports go to Mailpit until a real mail server is set in `.env`, for example Gmail with an
[app password](https://myaccount.google.com/apppasswords):

```
SMTP_HOST_IN_DOCKER=smtp.gmail.com
SMTP_PORT=587
SMTP_AUTH=true
SMTP_STARTTLS=true
SMTP_USERNAME=you@gmail.com
SMTP_PASSWORD=<app password>
MAIL_FROM=Analytics <you@gmail.com>
```

Then `bash deploy/deploy.sh --no-pull`.

## Backups

```bash
bash deploy/backup.sh     # databases, stored data and .env into backups/<date>
```

Copy them to your computer now and then:
`scp -i C:\path\to\ssh-key.key -r ubuntu@<public-ip>:realtime-analytics-platform/backups .`

## Your own domain later

Point an A record (e.g. `analytics.example.com`) at the server's IP, then in `.env` replace the
sslip.io name in `PUBLIC_HOST`, `KEYCLOAK_PUBLIC_URL`, `APP_ALLOWED_ORIGINS`, `APP_PUBLIC_URL` and
`MAIL_FROM`, and run `bash deploy/deploy.sh --no-pull`. Caddy gets the new certificate and Keycloak
accepts logins at the new address.

## Notes

- Keep `DATASOURCE_SECRET_KEY` in `.env` unchanged: it decrypts stored API credentials.
- The `caddy-data` volume holds the certificates; removing it often can hit Let's Encrypt limits.
- Oracle can reclaim Always Free instances that stay almost idle for a week; a platform in use is not idle.

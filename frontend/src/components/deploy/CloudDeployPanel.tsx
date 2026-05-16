import { useState } from 'react'
import { Globe, Copy, Check, ChevronDown, ChevronRight, ExternalLink, Cloud } from 'lucide-react'
import { cn } from '@/lib/utils'

const PLATFORMS = [
  {
    id:       'render',
    name:     'Render',
    badge:    'Easiest Free Tier',
    badgeColor:'bg-bull/10 text-bull border-bull/20',
    free:     'Free web service + 1GB PostgreSQL + 512MB Redis',
    link:     'https://render.com',
    logo:     '🟢',
    steps: [
      '1. Push code to GitHub',
      '2. Connect Render to your repo at render.com/new',
      '3. Render auto-detects render.yaml and deploys all services',
      '4. Set env vars: OPENAI_API_KEY or OLLAMA_HOST',
      '5. Your app goes live at https://<name>.onrender.com',
    ],
    cmd: 'cat render.yaml',
    warning: 'Free tier spins down after 15min inactivity (cold start ~30s)',
  },
  {
    id:       'railway',
    name:     'Railway',
    badge:    '$5 Free Credits',
    badgeColor:'bg-brand/10 text-brand border-brand/20',
    free:     '$5/month free credits · PostgreSQL + Redis included',
    link:     'https://railway.app',
    logo:     '🚂',
    steps: [
      '1. railway login (npm install -g @railway/cli)',
      '2. railway init in project root',
      '3. railway up — deploys via railway.toml',
      '4. railway add --plugin postgresql redis',
      '5. Set variables: railway variables set KEY=VALUE',
    ],
    cmd: 'railway up',
    warning: '$5 credits last ~2-3 weeks with full stack running',
  },
  {
    id:       'oci',
    name:     'OCI Always Free',
    badge:    'Most Generous',
    badgeColor:'bg-warn/10 text-warn border-warn/20',
    free:     '4 ARM Ampere cores + 24GB RAM + 200GB storage — FOREVER FREE',
    link:     'https://www.oracle.com/cloud/free/',
    logo:     '☁',
    steps: [
      '1. Create OCI account at oracle.com/cloud/free',
      '2. Launch ARM Ampere A1 VM (4 OCPU, 24GB RAM free)',
      '3. Install Docker + Docker Compose on the VM',
      '4. git clone your repo and run: docker compose -f docker-compose.oci.yml up -d',
      '5. Configure Security Group to open ports 80/443/8080',
      '6. (Optional) Use Nginx reverse proxy for HTTPS',
    ],
    cmd: 'docker compose -f docker-compose.oci.yml up -d',
    warning: 'Best free tier — enough for full stack with Ollama + Kafka',
  },
  {
    id:       'aws',
    name:     'AWS Free Tier',
    badge:    '12-Month Free',
    badgeColor:'bg-orange-500/10 text-orange-400 border-orange-500/20',
    free:     't2.micro EC2 + RDS db.t3.micro + ECR + 5GB S3',
    link:     'https://aws.amazon.com/free/',
    logo:     '🟡',
    steps: [
      '1. Build and push to ECR: docker build + aws ecr get-login-password',
      '2. Create ECS Fargate task using ecs-task-definition.json',
      '3. Create RDS PostgreSQL db.t3.micro (free tier 750h/month)',
      '4. Set up Application Load Balancer for HTTPS termination',
      '5. Deploy with: aws ecs update-service --force-new-deployment',
    ],
    cmd: 'aws ecs update-service --cluster mip --service mip-api --force-new-deployment',
    warning: 'RDS + ECS costs can exceed free tier after 12 months',
  },
  {
    id:       'gcp',
    name:     'Google Cloud Run',
    badge:    '$300 Credits + Always Free',
    badgeColor:'bg-blue-500/10 text-blue-400 border-blue-500/20',
    free:     '2M requests/month free + Cloud SQL free tier',
    link:     'https://cloud.google.com/run/pricing',
    logo:     '🔵',
    steps: [
      '1. gcloud init && gcloud auth login',
      '2. Enable: gcloud services enable run.googleapis.com',
      '3. Build: gcloud builds submit --config cloudbuild.yaml',
      '4. Deploy: gcloud run deploy mip-api --region us-central1',
      '5. Set env vars: gcloud run services update mip-api --set-env-vars KEY=VAL',
    ],
    cmd: 'gcloud run deploy mip-api --image gcr.io/$PROJECT/mip-api --region us-central1 --allow-unauthenticated',
    warning: 'Cloud SQL is NOT free — use Neon.tech (free Postgres) instead',
  },
  {
    id:       'azure',
    name:     'Azure Container Apps',
    badge:    '$200 Credits',
    badgeColor:'bg-sky-500/10 text-sky-400 border-sky-500/20',
    free:     '$200 credit (30 days) + 180k vCPU-seconds/month free',
    link:     'https://azure.microsoft.com/free/',
    logo:     '🔷',
    steps: [
      '1. az login && az group create --name mip-rg --location eastus',
      '2. az acr create --name mipregistry --sku Basic',
      '3. az containerapp env create --name mip-env',
      '4. az containerapp create --name mip-api --image mipregistry.azurecr.io/mip-api',
      '5. az containerapp ingress enable --type external --target-port 8080',
    ],
    cmd: 'az containerapp update --name mip-api --resource-group mip-rg --image mipregistry.azurecr.io/mip-api:latest',
    warning: 'Azure Postgres Flexible Server starts at ~$12/month after credits',
  },
]

function CopyButton({ text }: { text: string }) {
  const [copied, setCopied] = useState(false)
  const copy = () => {
    navigator.clipboard.writeText(text)
    setCopied(true)
    setTimeout(() => setCopied(false), 2000)
  }
  return (
    <button onClick={copy} className="p-1 rounded hover:bg-surface-500 text-gray-400 hover:text-white transition-colors">
      {copied ? <Check className="w-3.5 h-3.5 text-bull" /> : <Copy className="w-3.5 h-3.5" />}
    </button>
  )
}

function PlatformCard({ p }: { p: typeof PLATFORMS[0] }) {
  const [open, setOpen] = useState(false)

  return (
    <div className="bg-surface-300 border border-surface-500 rounded-lg overflow-hidden hover:border-brand/30 transition-colors">
      <button
        onClick={() => setOpen((o) => !o)}
        className="w-full flex items-center gap-3 px-4 py-3 text-left"
      >
        <span className="text-2xl">{p.logo}</span>
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2 flex-wrap">
            <span className="text-sm font-semibold text-white">{p.name}</span>
            <span className={cn('text-[10px] px-2 py-0.5 rounded-full border font-medium', p.badgeColor)}>
              {p.badge}
            </span>
          </div>
          <p className="text-xs text-gray-400 mt-0.5 truncate">{p.free}</p>
        </div>
        <a href={p.link} target="_blank" rel="noopener noreferrer"
          className="p-1 rounded hover:bg-surface-400 text-gray-400 hover:text-brand transition-colors"
          onClick={(e) => e.stopPropagation()}
        >
          <ExternalLink className="w-3.5 h-3.5" />
        </a>
        {open ? <ChevronDown className="w-4 h-4 text-gray-400" /> : <ChevronRight className="w-4 h-4 text-gray-400" />}
      </button>

      {open && (
        <div className="px-4 pb-4 space-y-3 animate-fade-in border-t border-surface-500">
          <div className="pt-3 space-y-1">
            {p.steps.map((step, i) => (
              <p key={i} className="text-xs text-gray-300 flex items-start gap-2">
                <span className="text-brand font-mono flex-shrink-0">›</span>
                {step}
              </p>
            ))}
          </div>

          <div className="bg-surface-200 rounded-lg p-2.5 flex items-center gap-2">
            <code className="flex-1 text-xs font-mono text-bull break-all">{p.cmd}</code>
            <CopyButton text={p.cmd} />
          </div>

          {p.warning && (
            <p className="text-[11px] text-warn flex items-start gap-1.5">
              <span className="flex-shrink-0">⚠</span>{p.warning}
            </p>
          )}
        </div>
      )}
    </div>
  )
}

const FREE_TIER_TABLE = [
  { platform:'Render',       compute:'512MB/0.1CPU',     db:'1GB PostgreSQL',      kafka:'❌ (use Redpanda)',  llm:'Ollama ❌ RAM',   verdict:'✅ Simple apps' },
  { platform:'Railway',      compute:'512MB RAM',         db:'1GB PostgreSQL',      kafka:'❌',               llm:'Groq API ✅',     verdict:'✅ Best DX'     },
  { platform:'OCI Always Free', compute:'24GB RAM 4CPU', db:'2 ATP DBs free',       kafka:'✅ Self-hosted',   llm:'Ollama ✅✅✅',   verdict:'🏆 Best overall' },
  { platform:'AWS Free',     compute:'1GB t2.micro',      db:'20GB RDS free',       kafka:'❌ (MSK $$$)',      llm:'Groq/OpenAI API',verdict:'✅ 12 months'   },
  { platform:'GCP Cloud Run', compute:'Pay-per-request', db:'Neon.tech (free)',     kafka:'❌ (use Redpanda)', llm:'Groq API ✅',    verdict:'✅ Serverless'  },
  { platform:'Azure CA',     compute:'$200 credits',      db:'$200 credits',        kafka:'❌',               llm:'Groq API ✅',    verdict:'⏳ 30 days'     },
]

export function CloudDeployPanel() {
  return (
    <div className="flex flex-col h-full overflow-y-auto">
      <div className="px-4 py-3 border-b border-surface-500 bg-surface-100">
        <div className="flex items-center gap-2">
          <Globe className="w-4 h-4 text-brand" />
          <h2 className="text-sm font-semibold text-white">Cloud Deployment Guide</h2>
          <span className="px-2 py-0.5 text-[10px] rounded-full bg-bull/10 text-bull border border-bull/20">
            100% Open Source + Free Tier
          </span>
        </div>
        <p className="text-xs text-gray-400 mt-1">All 6 platforms · Zero vendor lock-in · Docker-first</p>
      </div>

      <div className="p-4 space-y-4">
        {/* Free tier comparison table */}
        <div className="bg-surface-300 border border-surface-500 rounded-lg overflow-hidden">
          <div className="px-4 py-2.5 border-b border-surface-500">
            <p className="text-xs font-semibold text-white">Free Tier Comparison</p>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-[11px]">
              <thead>
                <tr className="bg-surface-200">
                  {['Platform','Compute','Database','Kafka','LLM','Verdict'].map((h) => (
                    <th key={h} className="px-3 py-2 text-left text-gray-400 font-medium border-b border-surface-500">{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {FREE_TIER_TABLE.map((row, i) => (
                  <tr key={i} className={cn('border-b border-surface-500/30', i % 2 === 0 && 'bg-surface-400/20')}>
                    <td className="px-3 py-2 font-medium text-white">{row.platform}</td>
                    <td className="px-3 py-2 text-gray-300 font-mono">{row.compute}</td>
                    <td className="px-3 py-2 text-gray-300">{row.db}</td>
                    <td className="px-3 py-2 text-gray-300">{row.kafka}</td>
                    <td className="px-3 py-2 text-gray-300">{row.llm}</td>
                    <td className="px-3 py-2 font-medium">{row.verdict}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        {/* Platform cards */}
        <div className="space-y-2">
          {PLATFORMS.map((p) => <PlatformCard key={p.id} p={p} />)}
        </div>

        {/* Open source stack summary */}
        <div className="bg-surface-300 border border-surface-500 rounded-lg p-4">
          <p className="text-xs font-semibold text-white mb-3 flex items-center gap-2">
            <Cloud className="w-3.5 h-3.5 text-brand" />
            100% Open Source Tech Stack
          </p>
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
            {[
              { cat:'Backend',   tech:'Spring Boot 3.4 + Spring AI 1.0 (Apache 2.0)' },
              { cat:'Frontend',  tech:'React 18 + Vite + TailwindCSS (MIT)' },
              { cat:'Database',  tech:'PostgreSQL 16 + pgvector (MIT/PostgreSQL)' },
              { cat:'Messaging', tech:'Apache Kafka 3.7 (Apache 2.0)' },
              { cat:'LLM Local', tech:'Ollama + Llama 3.1 (MIT)' },
              { cat:'Containers',tech:'Docker + Docker Compose (Apache 2.0)' },
              { cat:'CI/CD',     tech:'GitHub Actions (free for public repos)' },
              { cat:'Monitoring',tech:'Prometheus + Grafana (Apache 2.0)' },
              { cat:'Auth',      tech:'Keycloak (Apache 2.0) or Spring Security' },
            ].map(({ cat, tech }) => (
              <div key={cat} className="bg-surface-400 rounded-lg p-2.5">
                <p className="text-[10px] text-brand font-medium mb-0.5">{cat}</p>
                <p className="text-[10px] text-gray-300">{tech}</p>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  )
}

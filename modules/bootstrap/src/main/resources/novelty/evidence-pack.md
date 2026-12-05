# EVIDENCE PACK — Is Mahilo novel enough for a Q1 publication?

Read all of it before your first contribution. Facts below were checked against the original sources
(paper pages, arXiv, OpenAlex) by the person who prepared this pack, unless marked [UNVERIFIED].
If you cite anything NOT in this pack, mark it [from memory, unverified]. Never invent venues, numbers or DOIs.

## A. What Mahilo is

### A1. Original Mahilo (Python, github.com/wjayesh/mahilo, v0.5.0, commit 6c49bca, April 2025, ~3,650 lines)
- Tagline: "Multi-Agent Human-in-the-Loop Framework". No paper, no evaluation, no user study exists.
- A server hosts many agents. EACH AGENT HAS ITS OWN HUMAN, connected through its own WebSocket (text or voice).
- Agents do not call each other directly: `chat_with_agent` puts an envelope into a message broker persisted in SQLite
  (pending/processed/failed, retry, optional JWT signing). A background loop wakes the recipient agent.
- Each agent sees a slice of the other agents' recent context (last 7 messages per session).
- An agent can call `contact_human` to push a message to ITS OWN human. The LLM decides when (no fixed approval gate).
- `can_contact` lists restrict who may talk to whom. Policies (heuristic functions or natural-language rules judged
  by an LLM) can validate inter-agent messages (e.g. anti-loop, message length).
- Adapters wrap LangGraph and PydanticAI agents as Mahilo agents. The author markets it as an "agent control plane".
- Example: user A asks a Dispatcher agent; Dispatcher asks a Plumber agent; Plumber asks ITS human (a real plumber)
  via contact_human; the answer flows back to user A. Humans never talk to each other directly.

### A2. The Scala rebuild under study (repository minor-thesis-mahilo, a master's minor thesis)
- Hexagonal architecture (domain / application / adapters), Cats Effect, type-safe ports.
- Same concepts: MessageBroker with SQLite persistence and retry, ContactRule (who may talk to whom), Orchestrator /
  Expert roles, contact_human over per-agent WebSocket, policies, HMAC-signed envelopes, telemetry, web UI with one tab
  per agent.
- Pluggable engines: native tool loop, LangGraph4j, and a REMOTE engine contract over REST (a Python PydanticAI
  service runs agents for the Scala core). Each agent may use a different LLM (Claude, GPT, Gemini, Ollama).
- Example scenarios already running: home-repair dispatcher with proxy experts; sales/product/marketing team on three
  different engines; dev-team code review (author + 3 reviewers until all approve); interdisciplinary research council
  (PI, 4 disciplines, skeptic, engineer, shared board with phases and sign-off). THIS council is another example.
- No quantitative evaluation has been run yet. The only measurement so far: the Scala and Python versions produce the
  same message flow on a scripted (fake) LLM for one scenario.

## B. Competing hypotheses about Mahilo's novelty (to be tested, not assumed)

- H-Perplexity: (from a Perplexity answer the thesis author obtained) Mahilo's distinctive point is being a
  "control plane": connecting agents regardless of their original framework, managing agent communication, keeping
  humans in supervision. Suggested Q1 directions: HITL orchestration (when humans should intervene), context sharing
  (shared memory vs blackboard vs message passing), interoperability across LangGraph/AutoGen/CrewAI, safety and
  auditability (trace, permissions, approval checkpoints), an evaluation benchmark (task success, human intervention
  rate, latency, cost, hallucination). Perplexity named ChatRCA (TOSEM) as the closest Q1 paper.
- H-Review: (from a literature review done for the thesis) cross-framework interoperability is weak as a research
  claim because AutoGen, MCP and A2A already target it. The candidate novelty is the COMBINATION of
  (1) multi-principal: N humans, each with their own agent, agents coordinate on their behalf; and
  (2) agent-initiated, on-demand escalation: the agent itself decides when to ask ITS OWN human;
  plus (3) governance of inter-agent messages (broker + policies). The review warned that a Scala rebuild plus demos
  would likely be judged as overlapping AutoGen/ChatDev unless there is a measurable experiment.

## C. Prior work (closest first). Note what each one DOES cover.

1. AutoGen (Wu et al., COLM 2024; arXiv 2308.08155). Conversable agents, group chat with a manager, UserProxyAgent
   that asks a human ALWAYS / at TERMINATE / NEVER. Custom agents pluggable. Usually one human for the whole system,
   single process, no persistent broker or message policies. Evaluation: application demos (math, coding, QA).
2. Virtual Lab (Swanson et al., Nature 646:716-723, 2025, DOI 10.1038/s41586-025-09442-9). A human researcher guides
   an LLM "PI" agent, interdisciplinary scientist agents and a Scientific Critic agent in team and individual meetings;
   human words ~1% of the dialogue; nanobody designs validated in the wet lab. ONE human; meetings on a schedule.
3. HULA (Takerngsaksiri et al., ICSE-SEIP 2025, arXiv 2411.12924). AI Planner + AI Coder + a "Human Agent" (an
   engineer) inside Atlassian JIRA; 663 real issues; 82% plans approved; 59% of raised PRs merged; survey of 109
   engineers. Fixed approval gates; one engineer per issue; agents do not converse freely.
4. Meng et al., multi-agent framework with human-in-the-loop for legal terminology mapping (Artificial Intelligence
   and Law, 2025, DOI 10.1007/s10506-025-09490-6). ~10-agent pipeline, 2-3 human experts review EACH stage.
   Sequential pipeline; experts tied to stages, not to agents.
5. MAC (Chen et al., npj Digital Medicine 8:159, 2025). 4 doctor agents + supervisor diagnose 302 rare-disease cases;
   beats single GPT-4, CoT, Self-Refine, Self-Consistency. No human at run time.
6. ChatDev (Qian et al., ACL 2024). Fully autonomous software company of role agents via a chat chain; no human.
7. He, Treude, Lo. LLM-based multi-agent systems for software engineering: review, vision, road ahead
   (ACM TOSEM 34(5), 2025). Survey; human role discussed as future direction.
8. Sapkota et al. AI Agents vs. Agentic AI: taxonomy (Information Fusion 126, 2025/26). Conceptual, no experiments.
9. Xi et al. Rise and potential of LLM-based agents: a survey (Science China Inf. Sci. 68(2), 2025). Has separate
   sections on multi-agent and on human-agent interaction (instructor-executor and equal partnership); does not treat
   many humans + many agents together.
10. ChatRCA (Hui et al., ACM TOSEM 2026, DOI 10.1145/3842744). Root-cause analysis of cloud incidents with manager,
    observation, architecture, operations and expert agents; when results are uncertain or conflicting the system stops
    at checkpoints where THREE operations engineers confirm and arbitrate (consensus then arbitration). Top-1 accuracy
    91.11% TrainTicket, 86.67% China Mobile data, 87.80% GAIA; deployed. Central manager; shared checkpoints, not one
    human per agent.
11. Electric Elves (Scerri, Pynadath, Tambe, "Towards adjustable autonomy for the real world", JAIR 17, 2002;
    Chalupsky et al., AI Magazine 2002). EACH PERSON in a research group had a proxy agent ("Friday") that rescheduled
    meetings, ordered lunch, bid for presentation slots, and coordinated with other people's proxies. Core problem:
    ADJUSTABLE AUTONOMY = deciding when the agent acts alone vs transfers control to ITS human. Solved with
    transfer-of-control strategies chosen by an MDP (expected utility under uncertainty about user response, cost of
    delay and miscoordination). Deployed daily June-Dec 2000, ~10 users, ~700 meetings. Pre-LLM; hand-built domain
    models; one organization; narrow tasks.
12. Magentic Marketplace (Bansal et al., Microsoft Research, arXiv 2510.25779, Oct 2025). Open-source simulator of
    two-sided agentic markets: assistant agents represent consumers, service agents represent businesses, they search,
    message, propose and pay through a central market server. Findings: welfare drops with worse search and larger
    markets, strong first-proposal bias (10-30x advantage for fast responders), weaker models vulnerable to
    manipulation/prompt injection. NO human participants: humans are only the principals; HITL listed as future work.
13. Collaborative Gym / Co-Gym (Shao, Samuel, Jiang, Yang, Yang; arXiv 2412.15701; ICLR 2026 poster). Framework and
    evaluation suite for human-agent collaboration with a non-turn-taking interaction paradigm, simulated and real
    users; collaborative agents beat autonomous ones (real-user win rates 86% travel planning, 74% tabular analysis,
    66% related-work writing); communication and situational-awareness failures are common. ONE human, ONE agent team.
14. HILA / metacognitive policy optimization (Yang et al., arXiv 2603.07972, 2026, not peer reviewed). Multi-agent
    LLM learns WHEN to ask a human expert; main experiments use GPT-4o-mini as the simulated expert.
15. Other related (weaker): Farahani, Khan, Wuest, hybrid agentic AI in smart manufacturing (J. Manufacturing Systems
    86, 2026; LLM planner coordinates specialised agents, expert approves via CLI with audit log; proof of concept).
    LM-AIG (Lee, Son, Jia, J. Business and Psychology 2025; built on AutoGen, human feedback at the end).
    He et al. pragmatic tagging of peer review via HITL multi-agent (IP&M 63(6) 2026; abstract not read).
    Sami et al. Bridging Humans and LLMs (e-Informatica 2026; not Q1). MetaGPT, CAMEL [known LLM-MAS frameworks].
16. Interoperability standards: Model Context Protocol (MCP, Anthropic, Nov 2024; agent-to-tool/data) and Agent2Agent
    (A2A, Google, April 2025, later moved to the Linux Foundation; agent-to-agent tasks and messages across vendors and
    frameworks). Both directly target "connect agents regardless of framework".
17. Classic concepts any Q1 reviewer will expect: mixed-initiative interaction (Horvitz, CHI 1999), learning to defer
    to experts, KnowNo (robots asking for help under uncertainty, CoRL 2023) [from pack author's knowledge],
    principal-agent problems, BDI agents, contract net, agent organizations (AAMAS literature).

## D. Gaps the review flagged (to be challenged)
- No evaluated study of a peer network where N humans each own an agent and agents coordinate on their behalf with
  LLM-decided escalation to their own human, in a general-purpose framework, with message governance.
- Possible measures: number of human escalations, task quality, expert cognitive load (e.g. NASA-TLX), latency,
  token cost, policy false-block rate; versus "no human", "human approves every step", "single shared human".

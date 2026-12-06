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

## E. LLM-era prior art since Electric Elves (2024–2026), added 2026-12-06 after the first session
The user objected: "Electric Elves is from 2002; surely someone has redone it with LLMs." A targeted search confirmed
this. All entries below were checked against their arXiv/ACL pages on 2026-12-06. "Preprint" = not peer reviewed.

E1. MPAC: A Multi-Principal Agent Coordination Protocol (Qian, Fang, Li; Univ. Colorado Denver; arXiv 2604.09744,
    preprint, 2026). Argues MCP and A2A "assume a single controlling principal" and adds a protocol for agents of
    INDEPENDENT principals sharing state: session coordinator, intent declaration before action, conflicts as
    structured objects, governance layer that "must always expose an escalation path to a human principal",
    arbiter escalation. Python + TypeScript reference implementations, 7 live Claude demos (code editing, family
    trip planning). Evaluation: ONE run, 3 agents (wall-clock 131.8 s vs 27.4 s); the arbiter in the escalation demo
    was a Claude agent, not a human. No study of WHEN an agent should ask its own human.
E2. Pan, Lyu, Hou, Chen, He. "Your Agent Acts Differently When You're Around: How User Presence Changes Agent
    Behavior in Negotiation" (NYU/Stanford; arXiv 2610.36435, preprint, Oct 2026). Agents negotiate on behalf of
    users against other agents, with vs without an interactive user (framework "Present", 7 games, 8 models).
    Active user -> ~13.7% higher payout, mostly from an initial consultation; user presence also doubles
    counterparty-facing misaligned behavior (2.6% -> 5.5%). Compares "user present" vs "absent"; does not study a
    policy that decides selectively when to consult.
E3. CalBench (Zou, Yao, She, Hawkins; Stanford; arXiv 2605.09823, preprint, 2026). LLM-era Electric Elves scheduling:
    N agents each own a private calendar and negotiate shared meetings; measures coordination vs privacy leakage,
    7 models, 72 tasks, 504 games, CP-SAT oracle. No user in the loop.
E4. Multi-User Large Language Model Agents (Yang, Zhu, Zhu, Enríquez, Wang, Pentland, Bakker, Pei; arXiv
    2604.08567, preprint, 2026). Formalizes a "multi-principal decision problem" for ONE agent serving several users;
    frontier models fail to keep priorities under conflict and leak private information over turns.
E5. How Should Your Agent Talk to Mine? (Wang, Bibi, Lin, Torr, Gu; AIWILD workshop @ ICML 2026). SharedOS platform,
    PACT-PAIR (600 tasks) and PACT-Net (25 agents of different users in a simulated startup): cross-boundary
    agent-to-agent delegation; prompt-level privacy policies hit a ceiling, authors call for platform-level
    enforcement. Agents act autonomously; no consultation of the owner.
E6. HiL-Bench: Do Agents Know When to Ask for Help? (Trinh et al., Scale AI; arXiv 2604.09408, preprint, 2026).
    300 coding/SQL tasks with 1,131 hidden blockers, ask_human() tool, metric Ask-F1 (question precision x blocker
    recall); large "judgment gap" (e.g. 90.7% with full info vs 39.3% when the model must decide to ask); RL on
    Ask-F1 helps. SINGLE agent, SINGLE human.
E7. Act or Escalate? (DosSantos DiSorbo, Ju; Harvard/JHU; arXiv 2604.08588, preprint under review, 2026). One agent
    decides implement vs escalate to its principal under a cost ratio; implicit thresholds vary 53%->100%, 66% of
    model-conditions overconfident; SFT reaches the Bayes-optimal policy. Single agent; gives a ready-made
    cost-based optimal-escalation baseline and evidence that LLM self-assessed confidence is miscalibrated.
E8. GAIA: General Agency Interaction Architecture for LLM-Human B2B Negotiation (Zhao, Li; Alibaba/CUHK-SZ; arXiv
    2511.06262, preprint). Principal / LLM Delegate / Counterparty, information-gated progression, authorization
    boundaries, explicit ESCALATE state with structured payload to the principal. Bilateral only; conceptual, no
    empirical results.
E9. Whose Side Is Your Agent On? Multi-Party Principal Loyalty (Li, Shi; arXiv 2606.30383, preprint, 2026).
    PrincipalBench, 75 items, 13 models: an agent serving one principal against a counterparty leaks or over-refuses;
    a leak/over-refusal frontier no method crosses.
E10. Language Agents as Digital Representatives in Collective Decision-Making (Jarrett et al., Google DeepMind;
    arXiv 2502.09369, 2025). Each human represented by a fine-tuned LLM proxy in consensus finding. No escalation.
E11. Intelligent AI Delegation (Tomašev, Franklin, Osindero; Google DeepMind; arXiv 2602.11865, 2026). Conceptual
    framework: delegation chains, "liability firebreaks" that require renewed authority from a human principal,
    graduated authority by trust. No experiments.
E12. Levels of Autonomy for AI Agents (Feng, McDonald, Zhang; Univ. Washington; arXiv 2506.12469, Knight First
    Amendment Institute essay, 2025). Five user roles (operator, collaborator, consultant, approver, observer);
    names "when should an L3/L4 agent consult the user" as an OPEN question; autonomy certificates. Conceptual.
E13. Meeting Delegate: Benchmarking LLMs on Attending Meetings on Our Behalf (Hu et al., Microsoft; HCI+NLP workshop
    at EMNLP 2025, ACL Anthology 2025.hcinlp-1.24). One proxy per person in meetings; active vs cautious engagement.
E14. AI Delegates with a Dual Focus: Privacy and Strategic Self-Disclosure (Zhang et al., Microsoft/Nanjing; arXiv
    2409.17642). Delegate converses for its user; 50-person user study; no live consultation of the user.
E15. Magentic-UI: Towards Human-in-the-loop Agentic Systems (Mozannar et al., Microsoft Research; arXiv 2507.22358,
    2025). Co-planning, co-tasking, action guards, memory; single user, evaluated with simulated and real users.
E16. Ask-before-Plan: Proactive Language Agents for Real-World Planning (arXiv 2406.12639; Findings of EMNLP 2024).
    Agent predicts when to ask clarifying questions before planning. Single user.
E17. Managing Uncertainty in LLM-based Multi-Agent System Operation (Zhang, Yue, He; arXiv 2602.23005, 2026).
    Uncertainty lifecycle with an "Escalated" state handing decisions to humans; clinical case study, no numbers.
E18. Social Dynamics as Critical Vulnerabilities in LLM Collectives (Ko et al., KAIST; ACL 2026 long paper).
    A representative agent aggregating peer agents is swayed by conformity and rhetoric; no humans.

What the search did NOT find (as of 2026-12-06): an EMPIRICAL study where (a) several humans each own an agent,
(b) those agents coordinate with each other, and (c) each agent decides SELECTIVELY when to escalate to its OWN
human, compared against never/always/rule-based escalation on both task quality and human interruption. MPAC (E1)
has (a)(b) and a governance escalation path but no evaluation of (c); Present (E2) has (a)(b) and user consultation
but only present-vs-absent; HiL-Bench (E6) and Act-or-Escalate (E7) evaluate (c) for a single agent; CalBench (E3)
and PACT (E5) have (a)(b) with no human at all. Almost all of these are 2026 preprints: the window is closing.

## D. Gaps the review flagged (to be challenged)
- No evaluated study of a peer network where N humans each own an agent and agents coordinate on their behalf with
  LLM-decided escalation to their own human, in a general-purpose framework, with message governance.
  CHALLENGED by section E: the architecture (per-principal agents + governance + escalation path) is now claimed by
  MPAC (E1) and GAIA (E8); only the EVALUATED selective-escalation part may remain open.
- Possible measures: number of human escalations, task quality, expert cognitive load (e.g. NASA-TLX), latency,
  token cost, policy false-block rate; versus "no human", "human approves every step", "single shared human".

export interface KnowledgeCard {
  id: string;
  title: string;
  sha256_prefix: string;
  content: string;
}

export const KNOWLEDGE_CARDS: Record<string, KnowledgeCard> = {
  classifications: {
    id: "classifications",
    title: "NetSense Diagnostic Classifications",
    sha256_prefix: "kc_cls_v1",
    content:
      "healthy_coverage: adequate signal and low failure ratio. coverage_dead_zone: weak signal or elevated failures. congestion_like_degradation: adequate signal with degraded throughput/latency. handover_instability: elevated transitions. service_outage: high no_service/network_loss. interference_suspected: acceptable RSRP with degraded SINR. unclassified_degradation: abstention on insufficient or mixed evidence.",
  },
  congestion_caution: {
    id: "congestion_caution",
    title: "Congestion-Like Degradation Caution",
    sha256_prefix: "kc_cong_v1",
    content:
      "congestion_like_degradation is a handset-observed symptom, not proof of tower utilization or backhaul saturation. NetSense cannot confirm tower congestion, recommend tower installation, or blame an operator.",
  },
  evidence_and_thresholds: {
    id: "evidence_and_thresholds",
    title: "Evidence Strength, Sessions, and Privacy Thresholds",
    sha256_prefix: "kc_evid_v1",
    content:
      "distinct_session_count counts rotating 60-minute pseudonymous sessions, not unique people or devices. Minimum publication threshold is k = 10 sessions and >= 15 observations. Synthetic records validate pipeline behavior only.",
  },
};

export function selectKnowledgeCards(classifications: string[]): KnowledgeCard[] {
  const cards: KnowledgeCard[] = [KNOWLEDGE_CARDS.evidence_and_thresholds];
  if (classifications.includes("congestion_like_degradation")) {
    cards.push(KNOWLEDGE_CARDS.congestion_caution);
  }
  if (classifications.length > 0) {
    cards.push(KNOWLEDGE_CARDS.classifications);
  }
  return cards;
}

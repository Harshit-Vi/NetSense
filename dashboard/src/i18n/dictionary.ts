export type UiLocale = "en" | "hi";

export interface UiDictionary {
  reviewed: boolean;
  label: string;
  title: string;
  glossaryHeading: string;
  glossaryBody: string;
  exportCsv: string;
  printReport: string;
  periodLabel: string;
  networkLabel: string;
}

export const UI_DICTIONARY: Record<UiLocale, UiDictionary> = {
  en: {
    reviewed: true,
    label: "English",
    title: "NetSense Connectivity Intelligence",
    glossaryHeading: "How to read this (Glossary)",
    glossaryBody:
      "Observed Aggregates reflect k >= 10 distinct contributor sessions in 15-minute UTC buckets. " +
      "Inferred Estimates highlight model-flagged anomalies and do not confirm tower congestion. " +
      "RSRP (dBm) measures signal strength; SINR (dB) measures signal-to-noise quality; Drop Ratio is the lower-bounded failure share.",
    exportCsv: "Export CSV",
    printReport: "Print Community Report",
    periodLabel: "Period",
    networkLabel: "Network",
  },
  hi: {
    // OD-2: unreviewed locale is disabled in UI until human translation review is completed.
    reviewed: false,
    label: "हिन्दी",
    title: "नेटसेंस कनेक्टिविटी इंटेलिजेंस",
    glossaryHeading: "इसे कैसे पढ़ें (शब्दावली)",
    glossaryBody:
      "प्रेक्षित आंकड़े (Observed Aggregates) 15-मिनट UTC विंडो में कम से कम 10 अलग सत्रों पर आधारित हैं। " +
      "अनुमानित संकेत (Inferred Estimates) केवल मॉडल-आधारित हैं और टावर कंजेशन की पुष्टि नहीं करते।",
    exportCsv: "CSV निर्यात करें",
    printReport: "सामुदायिक रिपोर्ट प्रिंट करें",
    periodLabel: "अवधि",
    networkLabel: "नेटवर्क",
  },
};

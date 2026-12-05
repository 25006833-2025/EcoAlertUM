import {
  AssistantResponse,
  SupportedLanguage,
} from "./types";

export function createFallbackResponse(
  language: SupportedLanguage,
  _hazardDescription: string,
  hazardType?: string
): AssistantResponse {
  const isMalay = language === "ms";

  let steps: string[];

  switch (hazardType) {
    case "flood_level":
    case "rainfall":
      steps = isMalay
        ? [
            "Elakkan kawasan yang dinaiki air.",
            "Jangan meredah air banjir.",
            "Ikuti arahan keselamatan rasmi universiti.",
          ]
        : [
            "Avoid flooded areas.",
            "Do not enter floodwater.",
            "Follow official university safety instructions.",
          ];
      break;

    case "weather_warning":
      steps = isMalay
        ? [
            "Elakkan aktiviti luar semasa cuaca buruk.",
            "Berlindung di dalam bangunan yang selamat.",
            "Ikuti pengumuman cuaca rasmi.",
          ]
        : [
            "Avoid outdoor activities during severe weather.",
            "Seek shelter inside a safe building.",
            "Follow official weather announcements.",
          ];
      break;

    case "air_quality":
      steps = isMalay
        ? [
            "Kurangkan aktiviti luar jika kualiti udara tidak sihat.",
            "Rujuk maklumat kualiti udara rasmi.",
            "Dapatkan bantuan perubatan jika mengalami kesukaran bernafas.",
          ]
        : [
            "Reduce outdoor activities if air quality is unhealthy.",
            "Refer to official air quality information.",
            "Seek medical assistance if experiencing breathing difficulties.",
          ];
      break;

    default:
      steps = isMalay
        ? [
            "Berhati-hati apabila bergerak di kawasan kampus.",
            "Elakkan kawasan berbahaya.",
            "Ikuti pengumuman keselamatan rasmi universiti.",
          ]
        : [
            "Be cautious when moving around campus.",
            "Avoid hazardous areas.",
            "Follow official university safety announcements.",
          ];
  }

  return {
    status: "fallback",

    explanation: isMalay
      ? "Pembantu AI tidak tersedia buat masa ini. Keadaan semasa tidak dapat disahkan melalui pembantu AI. Sila rujuk maklumat dan pengumuman keselamatan rasmi."
      : "The AI assistant is currently unavailable. Current conditions cannot be confirmed through the assistant. Please refer to official hazard information and safety announcements.",

    steps,

    sources: [
      isMalay
        ? "Panduan keselamatan umum EcoAlert UM"
        : "General EcoAlert UM safety guidance",
    ],

    generatedBy: "rules",
  };
}
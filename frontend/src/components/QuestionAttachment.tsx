interface Props {
  url: string;
  contentType?: string | null;
  alt?: string;
  label?: string;
}

/** Показывает изображения прямо в вопросе, остальные вложения — аккуратной ссылкой. */
export default function QuestionAttachment({
  url,
  contentType,
  alt = "Изображение к вопросу",
  label,
}: Props) {
  if (contentType?.startsWith("image/")) {
    return (
      <figure className="question-attachment question-image-card">
        <a href={url} target="_blank" rel="noreferrer" className="question-image-link">
          <img src={url} alt={alt} className="question-image" loading="lazy" decoding="async" />
        </a>
        <figcaption>
          <span>{label ?? "Иллюстрация к вопросу"}</span>
          <a href={url} target="_blank" rel="noreferrer">Открыть полностью ↗</a>
        </figcaption>
      </figure>
    );
  }

  return (
    <a href={url} target="_blank" rel="noreferrer" download className="question-attachment question-file-link">
      <span className="question-file-icon" aria-hidden="true">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M21.4 11.6 12 21a6 6 0 0 1-8.5-8.5l9.1-9.1a4 4 0 0 1 5.7 5.7l-9.2 9.2a2 2 0 0 1-2.8-2.8l8.5-8.5" />
        </svg>
      </span>
      <span>
        <strong>{label ?? "Прикреплённый файл"}</strong>
        <small>Открыть или скачать файл</small>
      </span>
      <span className="question-file-arrow" aria-hidden="true">↗</span>
    </a>
  );
}

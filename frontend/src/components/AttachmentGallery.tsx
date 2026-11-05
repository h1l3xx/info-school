import { Attachment } from "../types";
import { formatSize } from "./ui";

interface Props {
  attachments: Attachment[];
  onRemove?: (id: number) => void;
}

export default function AttachmentGallery({ attachments, onRemove }: Props) {
  if (attachments.length === 0) return null;
  return (
    <div className="attachment-gallery">
      {attachments.map((attachment) => (
        <div className="attachment-card" key={attachment.id}>
          {attachment.contentType.startsWith("image/") ? (
            <a href={attachment.url} target="_blank" rel="noreferrer">
              <img src={attachment.url} alt={attachment.originalName} />
            </a>
          ) : <div className="attachment-file-icon" aria-hidden="true">📎</div>}
          <div className="attachment-meta">
            <a href={attachment.url} target="_blank" rel="noreferrer" download={attachment.originalName}>{attachment.originalName}</a>
            <span className="muted">{formatSize(attachment.sizeBytes)}</span>
          </div>
          {onRemove && (
            <button type="button" className="danger small" onClick={() => onRemove(attachment.id)}>
              Удалить
            </button>
          )}
        </div>
      ))}
    </div>
  );
}

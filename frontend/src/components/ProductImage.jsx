import { useState } from 'react'
import styles from './ProductImage.module.css'

// 상품 그림. 주소가 없거나(null) 그림이 오지 않으면 「사진 준비 중」 자리를 보인다. className 으로 크기를 정한다.
function ProductImage({ src, alt, className = '' }) {
  const [failedSrc, setFailedSrc] = useState(null)

  if (!src || failedSrc === src) {
    return (
      <div className={`${styles.placeholder} ${className}`} role="img" aria-label={`${alt} (사진 준비 중)`}>
        사진 준비 중
      </div>
    )
  }
  return (
    <img
      src={src}
      alt={alt}
      loading="lazy"
      className={`${styles.image} ${className}`}
      onError={() => setFailedSrc(src)}
    />
  )
}

export { ProductImage }

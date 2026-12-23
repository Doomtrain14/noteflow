import { useLayoutEffect, useRef, useState, type ImgHTMLAttributes } from 'react';

/** `<img>` that fades in (180 ms) once decoded instead of popping in line by line. */
export function FadeImage({ className = '', onLoad, onError, ...rest }: ImgHTMLAttributes<HTMLImageElement>) {
  const ref = useRef<HTMLImageElement>(null);
  const [shown, setShown] = useState(false);

  useLayoutEffect(() => {
    const img = ref.current;
    setShown(!!img && img.complete && img.naturalWidth > 0);
  }, [rest.src]);

  return (
    <img
      {...rest}
      ref={ref}
      data-loaded={shown}
      className={`nf-img-fade ${className}`}
      onLoad={e => {
        setShown(true);
        onLoad?.(e);
      }}
      onError={e => {
        setShown(true);
        onError?.(e);
      }}
    />
  );
}

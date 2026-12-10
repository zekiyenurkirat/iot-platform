/**
 * Öğe oluşturur. Metin çocukları her zaman metin düğümüdür (innerHTML hiç kullanılmaz): dışarıdan gelen veri,
 * ör. reddedilen mesajın gövdesi, HTML olarak yorumlanamaz.
 */
export function el<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  attributes: Record<string, string> = {},
  ...children: (Node | string)[]
): HTMLElementTagNameMap[K] {
  const element = document.createElement(tag);
  for (const [name, value] of Object.entries(attributes)) {
    element.setAttribute(name, value);
  }
  element.append(...children);
  return element;
}

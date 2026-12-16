import os
import textwrap

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyArrowPatch, FancyBboxPatch, Polygon

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "docs", "diagrams", "png")
FONT = {"family": "DejaVu Sans", "size": 10}


def figure(width, height):
    fig, ax = plt.subplots(figsize=(width, height))
    ax.set_xlim(0, width * 10)
    ax.set_ylim(0, height * 10)
    ax.axis("off")
    return fig, ax


def box(ax, x, y, w, h, text, wrap=26, bold=False, dashed=False, fill="white"):
    patch = FancyBboxPatch(
        (x, y), w, h, boxstyle="round,pad=0.6,rounding_size=1.6", linewidth=1.4, edgecolor="black",
        facecolor=fill, linestyle="--" if dashed else "-",
    )
    ax.add_patch(patch)
    wrapped = "\n".join(textwrap.fill(line, wrap) for line in text.split("\n"))
    ax.text(x + w / 2, y + h / 2, wrapped, ha="center", va="center", fontsize=FONT["size"],
            fontweight="bold" if bold else "normal", family=FONT["family"], linespacing=1.25)
    return (x, y, w, h)


def diamond(ax, x, y, w, h, text, wrap=18):
    ax.add_patch(Polygon([(x + w / 2, y + h), (x + w, y + h / 2), (x + w / 2, y), (x, y + h / 2)], closed=True,
                         linewidth=1.4, edgecolor="black", facecolor="white"))
    ax.text(x + w / 2, y + h / 2, textwrap.fill(text, wrap), ha="center", va="center", fontsize=9.5, family=FONT["family"])
    return (x, y, w, h)


def anchor(shape, side):
    x, y, w, h = shape
    return {"l": (x, y + h / 2), "r": (x + w, y + h / 2), "t": (x + w / 2, y + h), "b": (x + w / 2, y)}[side]


def arrow(ax, start, end, label=None, style="-|>", rad=0.0, dashed=False, label_offset=(0, 1.6)):
    ax.add_patch(FancyArrowPatch(start, end, arrowstyle=style, mutation_scale=14, linewidth=1.3, color="black",
                                 connectionstyle=f"arc3,rad={rad}", linestyle="--" if dashed else "-"))
    if label:
        ax.text((start[0] + end[0]) / 2 + label_offset[0], (start[1] + end[1]) / 2 + label_offset[1], label,
                ha="center", va="center", fontsize=9, family=FONT["family"], style="italic")


def voice_pipeline():
    fig, ax = figure(20, 9.4)
    ax.text(100, 92, "Обробка голосу: від мікрофона до оцінки", ha="center", fontsize=15, fontweight="bold", family=FONT["family"])
    mic = box(ax, 2, 50, 22, 22, "Мікрофон\nAudioRecord\n16, 44,1 або 48 кГц\nVOICE_RECOGNITION, запасне джерело MIC", wrap=22, bold=True)
    chunk = box(ax, 31, 54, 16, 14, "Блок звуку\nкожні 100 мс", wrap=16)
    wav = box(ax, 29, 76, 20, 11, "Запис у WAV-файл\nз необробленого звуку", wrap=20)
    peak = box(ax, 55, 56, 22, 12, "Піковий рівень\nблоку", wrap=22)
    health = box(ax, 55, 76, 22, 11, "Діагностика: 2,5 с тиші, мікрофон не передає звук", wrap=22, dashed=True)
    floor = box(ax, 84, 56, 24, 12, "Підлога шуму\nNoiseFloorTracker", wrap=24)
    bleed = box(ax, 84, 76, 24, 11, "Рівень фонограми у вступі та паузах\nBleedEstimator", wrap=24)
    gate = box(ax, 115, 60, 26, 16, "Шлюз голосу\nmax(0,4 · поріг чутливості; 2 · більша з оцінок фону)", wrap=24, bold=True)
    filt = box(ax, 55, 33, 22, 12, "Фільтр 90–1200 Гц\nбез гулу й шипіння", wrap=22)
    yin = box(ax, 84, 33, 24, 12, "YIN: висота звуку\n70–1000 Гц", wrap=24)
    smooth = box(ax, 115, 33, 26, 12, "Згладжування\nмедіана трьох значень", wrap=26)
    frame = box(ax, 148, 46, 24, 16, "Кадр голосу\nVoiceSample: час, гучність, висота, фон", wrap=24)
    screen = box(ax, 177, 60, 20, 16, "Екран: нота, центи, шкала рівня, колір «в ладу»", wrap=18)
    score = box(ax, 148, 20, 24, 14, "ScoreCalculator\nактивність × влучність у ноти", wrap=20, bold=True)
    result = box(ax, 177, 20, 20, 14, "Оцінка 0–100, зірки, збереження виконання", wrap=17)
    arrow(ax, anchor(mic, "r"), anchor(chunk, "l"))
    arrow(ax, anchor(chunk, "t"), (39, 76 - 0.7))
    arrow(ax, anchor(chunk, "r"), anchor(peak, "l"))
    arrow(ax, anchor(chunk, "r"), anchor(filt, "l"), rad=0.0)
    arrow(ax, anchor(peak, "t"), anchor(health, "b"), dashed=True)
    arrow(ax, anchor(peak, "r"), anchor(floor, "l"))
    arrow(ax, anchor(floor, "r"), (115, 64))
    arrow(ax, anchor(bleed, "r"), (115, 72))
    arrow(ax, anchor(filt, "r"), anchor(yin, "l"))
    arrow(ax, anchor(yin, "r"), anchor(smooth, "l"))
    arrow(ax, anchor(gate, "r"), (148, 58))
    arrow(ax, anchor(smooth, "r"), (148, 50))
    arrow(ax, anchor(frame, "r"), (177, 68), rad=0.0)
    arrow(ax, anchor(frame, "b"), anchor(score, "t"))
    arrow(ax, anchor(score, "r"), anchor(result, "l"))
    ax.text(2, 6, "Суцільна лінія: потік даних. Пунктир: діагностика.\nЗапис у файл іде з необробленого звуку, а аналіз висоти з відфільтрованого.", fontsize=10, family=FONT["family"], va="center")
    fig.savefig(os.path.join(OUT, "18-flow-voice-pipeline.png"), dpi=170, bbox_inches="tight", facecolor="white")
    plt.close(fig)


def request_pipeline():
    fig, ax = figure(14, 12.4)
    ax.text(70, 120, "Обробка запиту сервером: етапи конвеєра", ha="center", fontsize=14, fontweight="bold", family=FONT["family"])
    stages = [
        ("1. Ідентифікатор запиту\nX-Request-Id клієнта або UUID", None),
        ("2. Розбір адреси", "400 некоректна адреса"),
        ("3. CORS\npreflight → 204", None),
        ("4. Пошук маршруту\nHEAD як GET, OPTIONS → Allow", "404 / 405 з Allow"),
        ("5. Відсікання навантаження\nMAX_INFLIGHT", "503 overloaded\nRetry-After"),
        ("6. Ліміт частоти\nавтентифікація / інтеграції / API", "429 Retry-After"),
        ("7. Автентифікація й роль", "401 / 403"),
        ("8. Читання тіла з обмеженням\nJSON або сирі байти", "400 / 413 / 415"),
        ("9. Обробник маршруту\nсервіс → репозиторій → SQLite", "404 / 409 / 423 / 502"),
        ("10. Відповідь\nзаголовки безпеки, ETag, Content-Length", None),
    ]
    top = 112
    step = 10.6
    shapes = []
    for index, (text, error) in enumerate(stages):
        y = top - index * step - 8
        shape = box(ax, 18, y, 56, 8, text, wrap=44, bold=(index in (8, 9)))
        shapes.append(shape)
        if error:
            err = box(ax, 90, y, 36, 8, error, wrap=30, dashed=True)
            arrow(ax, anchor(shape, "r"), anchor(err, "l"), dashed=True)
    for upper, lower in zip(shapes, shapes[1:]):
        arrow(ax, anchor(upper, "b"), anchor(lower, "t"))
    arrow(ax, (46, 118), anchor(shapes[0], "t"))
    sink = box(ax, 90, 4, 36, 8, "Метрики й рядок журналу\nз requestId, статусом, тривалістю", wrap=34)
    arrow(ax, anchor(shapes[-1], "r"), anchor(sink, "l"), rad=0.0)
    ax.text(90, 15.6, "Помилка на будь-якому етапі перетворюється\nна єдиний формат {error: {code, message}, requestId}", ha="left", va="center", fontsize=9.5, family=FONT["family"], style="italic")
    fig.savefig(os.path.join(OUT, "19-flow-request-pipeline.png"), dpi=170, bbox_inches="tight", facecolor="white")
    plt.close(fig)


if __name__ == "__main__":
    voice_pipeline()
    request_pipeline()
    print("діаграми створено")

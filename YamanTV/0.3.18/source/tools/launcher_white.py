from PIL import Image, ImageDraw

def white_tile(mark, rounded):
    """Add white only inside the legacy icon tile. Keep outer corners transparent."""
    w, h = mark.size
    assert w == h
    # Supersample the tile boundary without changing the approved artwork at this density.
    shape = Image.new('L', (w*4, h*4))
    pen = ImageDraw.Draw(shape)
    box = (0, 0, w*4-1, h*4-1)
    if rounded:
        pen.ellipse(box, fill=255)
    else:
        pen.rounded_rectangle(box, radius=round(w*.18*4), fill=255)
    shape = shape.resize((w, h), Image.Resampling.LANCZOS)
    tile = Image.new('RGBA', (w, h), (255,255,255,0)); tile.putalpha(shape)
    tile.alpha_composite(mark)
    return tile

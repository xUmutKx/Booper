package mobile

import (
	"bytes"
	"image"
	"image/jpeg"
	_ "image/png"
)

// jpegThumb makes WhatsApp's inline preview: a small JPEG (longest side 100 px) and the original size.
func jpegThumb(data []byte) ([]byte, int, int) {
	src, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, 0, 0
	}
	b := src.Bounds()
	w, h := b.Dx(), b.Dy()
	if w <= 0 || h <= 0 {
		return nil, 0, 0
	}
	tw, th := 100, 100
	if w >= h {
		th = h * 100 / w
	} else {
		tw = w * 100 / h
	}
	if tw < 1 {
		tw = 1
	}
	if th < 1 {
		th = 1
	}
	dst := image.NewRGBA(image.Rect(0, 0, tw, th))
	// box filter: average all source pixels that fall into each target pixel
	for y := 0; y < th; y++ {
		y0, y1 := b.Min.Y+y*h/th, b.Min.Y+(y+1)*h/th
		if y1 <= y0 {
			y1 = y0 + 1
		}
		for x := 0; x < tw; x++ {
			x0, x1 := b.Min.X+x*w/tw, b.Min.X+(x+1)*w/tw
			if x1 <= x0 {
				x1 = x0 + 1
			}
			var r, g, bl, n uint64
			sy := (y1 - y0 + 3) / 4
			sx := (x1 - x0 + 3) / 4
			for yy := y0; yy < y1; yy += max(1, sy) {
				for xx := x0; xx < x1; xx += max(1, sx) {
					cr, cg, cb, _ := src.At(xx, yy).RGBA()
					r, g, bl, n = r+uint64(cr), g+uint64(cg), bl+uint64(cb), n+1
				}
			}
			if n == 0 {
				n = 1
			}
			o := dst.PixOffset(x, y)
			dst.Pix[o], dst.Pix[o+1], dst.Pix[o+2], dst.Pix[o+3] = uint8(r/n>>8), uint8(g/n>>8), uint8(bl/n>>8), 255
		}
	}
	var buf bytes.Buffer
	if jpeg.Encode(&buf, dst, &jpeg.Options{Quality: 60}) != nil {
		return nil, 0, 0
	}
	return buf.Bytes(), w, h
}

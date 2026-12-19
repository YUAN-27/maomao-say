# 猫猫说预设

从用户提供的视频首帧提取 [frame.png](../android/assets/frame.png)，运行时只显示气泡区域。内置 imagegen 以该帧为输入，生成 [kitten.png](../android/assets/kitten.png) 作为无气泡底图。因生成补全存在细节差异，未声称还原被遮挡的真实像素。

Prompt

Precise localized inpainting of the provided square 576x576 video frame. Remove ONLY the entire opaque white 3D speech bubble and its white tail at upper left. In its place reconstruct the underlying slanted black tablet frame and cyan blue sky screen and green pillow and fabric folds where concealed. The finished picture must contain NO speech bubble, NO text, no characters or graphics on the screen, no added elements. Keep everything else EXACTLY as in the input, especially the exact baby kitten's tiny face, eyes, proportions, the green gingham blanket, wooden bed, background, camera framing, blurred low resolution compression, brightness and colors. This is a matching clean plate for a video, no enhancement, no sharpening, no redraw. Same 1:1 aspect ratio, same full frame.

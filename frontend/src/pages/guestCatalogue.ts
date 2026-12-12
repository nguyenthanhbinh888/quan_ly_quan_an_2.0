// Match current menu copy exactly so edits made by staff are always visible.
const english: Record<string, string> = {
  'Gỏi Bò Bóp Thấu': 'Lime beef salad', 'Salad Cá Hồi Na Uy': 'Norwegian salmon salad',
  'Bò Lúc Lắc Khoai Tây': 'Shaking beef with fries', 'Bò né sốt tiêu đen': 'Sizzling black pepper beef',
  'bún chả': 'Grilled pork with rice noodles', 'Cơm Chiên Dương Châu': 'Yangzhou fried rice',
  'gà rang muối': 'Salt-roasted chicken', 'Lẩu Hải Sản Chua Cay': 'Hot and sour seafood hot pot',
  'thịt chó 7 món': 'Seven-course dog meat platter', 'thịt nướng': 'Grilled meat',
  'Bia Heineken Bạc': 'Heineken Silver', 'Trà Đào Cam Sả': 'Peach, orange and lemongrass tea',
  'Chè Hạt Sen Long Nhãn': 'Lotus seed and longan dessert',
  'Món Khai Vị': 'Starters', 'Món Chính': 'Main courses', 'Đồ Uống': 'Drinks', 'Tráng Miệng': 'Desserts',
  'Thịt bò non tái chanh trộn hành tây, bắp chuối và đậu phộng': 'Lime-cured beef with onions, banana blossom and peanuts.',
  'Salad cá hồi sốt mè rang': 'Salmon salad with toasted sesame dressing.',
  'Bò phi-lê thái quân cờ xào tiêu đen ăn kèm khoai tây chiên giòn': 'Diced beef fillet with black pepper and crispy fries.',
  'ngon nhức nách': 'Rich and flavourful.', 'thịt lợn rừng': 'Wild boar.',
  'Cơm chiên tơi xốp với lạp xưởng, tôm, trứng và đậu Hà Lan': 'Fried rice with sausage, shrimp, egg and peas.',
  'gà ri thơm ngon': 'Fragrant Vietnamese chicken.',
  'Tôm càng, mực ống, nghêu ngọt trong nước lẩu chua cay đậm đà': 'Prawns, squid and clams in a hot and sour broth.',
  'thịt chó 7 món thơm phức': 'Seven fragrant dog meat dishes.',
  'thịt chó nướng riềng mẻ': 'Dog meat grilled with galangal and fermented rice.',
  'Bia chai ướp lạnh sảng khoái': 'Served chilled by the bottle.',
  'Trà thanh nhiệt thơm hương sả và cam tươi kèm đào miếng giòn': 'Refreshing tea with lemongrass, fresh orange and peach slices.',
  'Hạt sen bùi béo nấu cùng long nhãn ngọt thanh và đường phèn': 'Lotus seeds simmered with longan and rock sugar.',
}
export const translateDish = (value: string, en: boolean) => en ? english[value.trim()] ?? value : value

const ingredientNames = new Map<string, string>([
  ['thịt chó','Dog meat'],['bò','Beef'],['gà','Chicken'],['lợn rừng','Wild boar'],['cá hồi','Salmon'],
  ['chanh','Lime'],['hành tây','Onion'],['bắp chuối','Banana blossom'],['đậu phộng','Peanut'],
  ['mè rang','Toasted sesame'],['tiêu đen','Black pepper'],['khoai tây','Potato'],['cơm','Rice'],
  ['tôm','Shrimp'],['mực','Squid'],['nghêu','Clams'],['trứng','Egg'],['lạp xưởng','Sausage'],
  ['đậu hà lan','Peas'],['riềng','Galangal'],['mẻ','Fermented rice'],['đào','Peach'],
  ['cam','Orange'],['sả','Lemongrass'],['hạt sen','Lotus seeds'],['long nhãn','Longan'],['đường phèn','Rock sugar'],
])
export function translateIngredient(name: string, en: boolean) {
  return en ? ingredientNames.get(name.trim().toLocaleLowerCase('vi')) ?? name : name
}

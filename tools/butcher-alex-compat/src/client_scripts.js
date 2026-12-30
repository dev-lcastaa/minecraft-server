JEIEvents.information(event => {
  for (var i = 0; i < bacItems.length; i++) {
    event.addItem(bacItems[i], [
      'Right-click a meat hook (or the top of a solid block) with this carcass, then cut it with a knife.'
    ])
  }
})
